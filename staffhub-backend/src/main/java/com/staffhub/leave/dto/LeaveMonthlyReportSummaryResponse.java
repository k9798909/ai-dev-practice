package com.staffhub.leave.dto;

import java.math.BigDecimal;

/**
 * HR 請假月報頂部 KPI 摘要（對應 Spec-012）。
 */
public record LeaveMonthlyReportSummaryResponse(
        String month,
        int totalEmployees,
        int employeesWithLeave,
        int employeesWithoutLeave,
        BigDecimal totalApprovedDays,
        BigDecimal totalPendingDays) {}
