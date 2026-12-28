package com.staffhub.leave.dto;

/**
 * 年度批次初始化假別額度結果 DTO。
 */
public record BatchInitLeaveBalanceResult(
        Integer year,
        String leaveType,
        int createdCount,
        int skippedCount) {}
