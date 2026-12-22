package com.staffhub.leave.dto;

import com.staffhub.leave.enums.LeaveStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 請假單分頁查詢條件 DTO（統一遵循 Spec-008 {@code page>=1}、{@code size 1..100}）。
 */
public record LeaveQueryRequest(
        LeaveStatus status,
        String leaveType,
        Long departmentId,
        String keyword,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDateFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDateTo,
        @Min(value = 1, message = "頁碼不可小於 1") Integer page,
        @Min(value = 1, message = "每頁筆數不可小於 1") @Max(value = 100, message = "每頁筆數不可超過 100") Integer size) {

    public int resolvedPage() {
        return page == null || page < 1 ? 1 : page;
    }

    public int resolvedSize() {
        if (size == null || size < 1) {
            return 20;
        }
        return Math.min(size, 100);
    }

    public String normalizedKeyword() {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    public String normalizedLeaveType() {
        if (leaveType == null || leaveType.isBlank()) {
            return null;
        }
        return leaveType.trim();
    }
}
