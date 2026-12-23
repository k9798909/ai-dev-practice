package com.staffhub.leave.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.leave.enums.LeavePeriod;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * 請假天數純 Java 計算器（不依賴 Spring 或資料庫，支援毫秒級單元測試）。
 *
 * <p>規則（Spec-010 Gate 1 拍板）：
 * <ul>
 *   <li>採 {@code DATE + FULL/AM/PM} 粒度，最小單位 {@code 0.5} 天。</li>
 *   <li>自動排除週六與週日（未含國定假日行事曆）。</li>
 *   <li>單日請假（{@code startDate == endDate}）：{@code startPeriod} 須等於 {@code endPeriod}（{@code FULL}=1.0，{@code AM}/{@code PM}=0.5）。</li>
 *   <li>跨日請假（{@code startDate < endDate}）：起始日支援 {@code FULL}/{@code PM}（不可為 {@code AM}，若要首日整天請選 {@code FULL}），結束日支援 {@code FULL}/{@code AM}（不可為 {@code PM}，若要末日整天請選 {@code FULL}）。</li>
 * </ul>
 */
public class LeaveDurationCalculator {

    private static final BigDecimal HALF_DAY = new BigDecimal("0.5");
    private static final BigDecimal FULL_DAY = new BigDecimal("1.0");

    /**
     * 驗證起訖日期與時段並計算請假總天數（自動排除週六與週日）。
     *
     * @param startDate   起始日期
     * @param startPeriod 起始時段
     * @param endDate     結束日期
     * @param endPeriod   結束時段
     * @return 排除週末後之總天數（至少 {@code 0.5} 天）
     */
    public BigDecimal calculate(
            LocalDate startDate, LeavePeriod startPeriod, LocalDate endDate, LeavePeriod endPeriod) {
        if (startDate == null || endDate == null || startPeriod == null || endPeriod == null) {
            throw new BusinessException("請假起訖日期與時段不可為空");
        }
        if (endDate.isBefore(startDate)) {
            throw new BusinessException("請假結束日期不可早於起始日期");
        }

        if (startDate.equals(endDate)) {
            if (startPeriod != endPeriod) {
                throw new BusinessException("單日請假之起始與結束時段必須相同（請選擇全日、上午或下午）");
            }
            if (isWeekend(startDate)) {
                throw new BusinessException("所選請假期間僅含週末，實際請假天數為 0 天");
            }
            return startPeriod == LeavePeriod.FULL ? FULL_DAY : HALF_DAY;
        }

        if (startPeriod == LeavePeriod.AM) {
            throw new BusinessException("跨日請假之起始時段僅可選擇「全日」或「下午」");
        }
        if (endPeriod == LeavePeriod.PM) {
            throw new BusinessException("跨日請假之結束時段僅可選擇「全日」或「上午」");
        }

        BigDecimal total = BigDecimal.ZERO;
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            if (!isWeekend(cursor)) {
                if (cursor.equals(startDate)) {
                    total = total.add(startPeriod == LeavePeriod.PM ? HALF_DAY : FULL_DAY);
                } else if (cursor.equals(endDate)) {
                    total = total.add(endPeriod == LeavePeriod.AM ? HALF_DAY : FULL_DAY);
                } else {
                    total = total.add(FULL_DAY);
                }
            }
            cursor = cursor.plusDays(1);
        }

        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("所選請假期間僅含週末，實際請假天數為 0 天");
        }
        return total;
    }

    /**
     * 判斷兩段日期與時段區間是否重疊（用於防止重複請假）。
     */
    public boolean overlaps(
            LocalDate startA,
            LeavePeriod startPeriodA,
            LocalDate endA,
            LeavePeriod endPeriodA,
            LocalDate startB,
            LeavePeriod startPeriodB,
            LocalDate endB,
            LeavePeriod endPeriodB) {
        // 將每一天的半日映射為整數半日索引：day * 2 (AM), day * 2 + 1 (PM)
        long aFrom = toHalfDayStart(startA, startPeriodA);
        long aTo = toHalfDayEnd(endA, endPeriodA);
        long bFrom = toHalfDayStart(startB, startPeriodB);
        long bTo = toHalfDayEnd(endB, endPeriodB);
        return aFrom <= bTo && bFrom <= aTo;
    }

    /**
     * 計算指定請假單區間與目標日期區間（例如某月份 {@code [monthStart, monthEnd]}）交集之實際請假天數（排除週六與週日）。
     *
     * <p>若無交集或交集僅含週末，回傳 {@link BigDecimal#ZERO}。
     */
    public BigDecimal calculateOverlapDays(
            LocalDate startDate,
            LeavePeriod startPeriod,
            LocalDate endDate,
            LeavePeriod endPeriod,
            LocalDate rangeStart,
            LocalDate rangeEnd) {
        if (startDate == null
                || endDate == null
                || startPeriod == null
                || endPeriod == null
                || rangeStart == null
                || rangeEnd == null
                || endDate.isBefore(startDate)
                || rangeEnd.isBefore(rangeStart)) {
            return BigDecimal.ZERO;
        }

        LocalDate effectiveStart = startDate.isAfter(rangeStart) ? startDate : rangeStart;
        LocalDate effectiveEnd = endDate.isBefore(rangeEnd) ? endDate : rangeEnd;
        if (effectiveEnd.isBefore(effectiveStart)) {
            return BigDecimal.ZERO;
        }

        BigDecimal total = BigDecimal.ZERO;
        LocalDate cursor = effectiveStart;
        while (!cursor.isAfter(effectiveEnd)) {
            if (!isWeekend(cursor)) {
                boolean hasAm = true;
                boolean hasPm = true;
                if (cursor.equals(startDate) && startPeriod == LeavePeriod.PM) {
                    hasAm = false;
                }
                if (cursor.equals(endDate) && endPeriod == LeavePeriod.AM) {
                    hasPm = false;
                }
                if (hasAm && hasPm) {
                    total = total.add(FULL_DAY);
                } else if (hasAm || hasPm) {
                    total = total.add(HALF_DAY);
                }
            }
            cursor = cursor.plusDays(1);
        }
        return total;
    }

    private static long toHalfDayStart(LocalDate date, LeavePeriod period) {
        long base = date.toEpochDay() * 2L;
        return period == LeavePeriod.PM ? base + 1L : base;
    }

    private static long toHalfDayEnd(LocalDate date, LeavePeriod period) {
        long base = date.toEpochDay() * 2L;
        return period == LeavePeriod.AM ? base : base + 1L;
    }

    private static boolean isWeekend(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }
}
