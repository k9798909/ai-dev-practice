package com.staffhub.leave.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 假別額度查詢條件 DTO。
 */
public record LeaveBalanceQueryRequest(
        @Min(value = 2000, message = "年度不可小於 2000")
        @Max(value = 2100, message = "年度不可大於 2100")
        Integer year,
        Long departmentId,
        String leaveType,
        String keyword,
        Integer page,
        Integer size) {

    public int resolvedPage() {
        return (page == null || page < 1) ? 1 : page;
    }

    public int resolvedSize() {
        if (size == null || size < 1) {
            return 20;
        }
        return Math.min(size, 100);
    }

    public String normalizedLeaveType() {
        return (leaveType == null || leaveType.isBlank()) ? null : leaveType.trim();
    }

    public String normalizedKeyword() {
        return (keyword == null || keyword.isBlank()) ? null : keyword.trim();
    }
}
