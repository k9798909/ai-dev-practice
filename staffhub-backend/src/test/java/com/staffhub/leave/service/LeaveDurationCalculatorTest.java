package com.staffhub.leave.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.leave.enums.LeavePeriod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeaveDurationCalculatorTest {

    private final LeaveDurationCalculator calculator = new LeaveDurationCalculator();

    @Test
    @DisplayName("單日請假：全日 1.0 天、上午 0.5 天、下午 0.5 天")
    void singleDayPeriods() {
        LocalDate monday = LocalDate.of(2026, 12, 21); // Mon
        assertThat(calculator.calculate(monday, LeavePeriod.FULL, monday, LeavePeriod.FULL))
                .isEqualByComparingTo("1.0");
        assertThat(calculator.calculate(monday, LeavePeriod.AM, monday, LeavePeriod.AM))
                .isEqualByComparingTo("0.5");
        assertThat(calculator.calculate(monday, LeavePeriod.PM, monday, LeavePeriod.PM))
                .isEqualByComparingTo("0.5");
    }

    @Test
    @DisplayName("單日請假時段不一致應拒絕")
    void singleDayMismatchedPeriodRejected() {
        LocalDate monday = LocalDate.of(2026, 12, 21);
        assertThatThrownBy(() -> calculator.calculate(monday, LeavePeriod.AM, monday, LeavePeriod.PM))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("必須相同");
    }

    @Test
    @DisplayName("跨日請假：自動排除週六與週日並正確計算半日")
    void crossDayExcludesWeekendAndHandlesHalfDays() {
        LocalDate friday = LocalDate.of(2026, 12, 18); // Fri
        LocalDate tuesday = LocalDate.of(2026, 12, 22); // Tue (skip Sat 19, Sun 20)

        // Fri FULL (1) + Mon FULL (1) + Tue FULL (1) = 3.0
        assertThat(calculator.calculate(friday, LeavePeriod.FULL, tuesday, LeavePeriod.FULL))
                .isEqualByComparingTo("3.0");
        // Fri PM (0.5) + Mon FULL (1) + Tue AM (0.5) = 2.0
        assertThat(calculator.calculate(friday, LeavePeriod.PM, tuesday, LeavePeriod.AM))
                .isEqualByComparingTo("2.0");
    }

    @Test
    @DisplayName("僅含週末之請假區間應拒絕")
    void weekendOnlyRejected() {
        LocalDate saturday = LocalDate.of(2026, 12, 19);
        LocalDate sunday = LocalDate.of(2026, 12, 20);

        assertThatThrownBy(() -> calculator.calculate(saturday, LeavePeriod.FULL, saturday, LeavePeriod.FULL))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("僅含週末");
        assertThatThrownBy(() -> calculator.calculate(saturday, LeavePeriod.FULL, sunday, LeavePeriod.FULL))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("僅含週末");
    }

    @Test
    @DisplayName("跨日不合法起訖時段與倒置日期應拒絕")
    void invalidRangeOrPeriodRejected() {
        LocalDate mon = LocalDate.of(2026, 12, 21);
        LocalDate tue = LocalDate.of(2026, 12, 22);

        assertThatThrownBy(() -> calculator.calculate(tue, LeavePeriod.FULL, mon, LeavePeriod.FULL))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可早於");
        assertThatThrownBy(() -> calculator.calculate(mon, LeavePeriod.AM, tue, LeavePeriod.FULL))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("起始時段");
        assertThatThrownBy(() -> calculator.calculate(mon, LeavePeriod.FULL, tue, LeavePeriod.PM))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("結束時段");
    }

    @Test
    @DisplayName("半日重疊判斷：同日 AM 與 PM 不重疊，FULL 與 AM/PM 重疊")
    void halfDayOverlapDetection() {
        LocalDate mon = LocalDate.of(2026, 12, 21);
        LocalDate tue = LocalDate.of(2026, 12, 22);

        assertThat(calculator.overlaps(
                        mon, LeavePeriod.AM, mon, LeavePeriod.AM, mon, LeavePeriod.PM, mon, LeavePeriod.PM))
                .isFalse();
        assertThat(calculator.overlaps(
                        mon, LeavePeriod.FULL, mon, LeavePeriod.FULL, mon, LeavePeriod.AM, mon, LeavePeriod.AM))
                .isTrue();
        assertThat(calculator.overlaps(
                        mon, LeavePeriod.PM, tue, LeavePeriod.AM, tue, LeavePeriod.AM, tue, LeavePeriod.AM))
                .isTrue();
        assertThat(calculator.overlaps(
                        mon, LeavePeriod.PM, mon, LeavePeriod.PM, tue, LeavePeriod.AM, tue, LeavePeriod.AM))
                .isFalse();
    }

    @Test
    @DisplayName("跨月交集天數：依目標月份裁切並保留半日與排除週末")
    void calculateOverlapDaysAcrossMonths() {
        // 2026-11-30 (Mon) FULL ~ 2026-12-02 (Wed) AM
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        LocalDate dec01 = LocalDate.of(2026, 12, 1);
        LocalDate dec02 = LocalDate.of(2026, 12, 2);
        LocalDate dec31 = LocalDate.of(2026, 12, 31);

        // 12 月僅計入 12/01 FULL (1.0) + 12/02 AM (0.5) = 1.5
        assertThat(calculator.calculateOverlapDays(
                        nov30, LeavePeriod.FULL, dec02, LeavePeriod.AM, dec01, dec31))
                .isEqualByComparingTo("1.5");

        // 11 月僅計入 11/30 FULL (1.0)
        assertThat(calculator.calculateOverlapDays(
                        nov30, LeavePeriod.FULL, dec02, LeavePeriod.AM, LocalDate.of(2026, 11, 1), nov30))
                .isEqualByComparingTo("1.0");

        // 無交集回傳 0
        assertThat(calculator.calculateOverlapDays(
                        nov30, LeavePeriod.FULL, dec02, LeavePeriod.AM, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)))
                .isEqualByComparingTo("0");

        // 單日半日落在月份區間內
        assertThat(calculator.calculateOverlapDays(
                        dec02, LeavePeriod.PM, dec02, LeavePeriod.PM, dec01, dec31))
                .isEqualByComparingTo("0.5");

        // 僅與週末重疊回傳 0
        LocalDate fri = LocalDate.of(2026, 12, 18);
        LocalDate sun = LocalDate.of(2026, 12, 20);
        assertThat(calculator.calculateOverlapDays(
                        fri, LeavePeriod.FULL, sun, LeavePeriod.FULL, LocalDate.of(2026, 12, 19), sun))
                .isEqualByComparingTo("0");
    }
}
