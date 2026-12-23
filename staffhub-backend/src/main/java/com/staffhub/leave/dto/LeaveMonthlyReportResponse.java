package com.staffhub.leave.dto;

import java.util.List;

/**
 * HR 請假月報完整回應 DTO（含 KPI 摘要、動態假別欄位與分頁列表，對應 Spec-012）。
 */
public record LeaveMonthlyReportResponse(
        LeaveMonthlyReportSummaryResponse summary,
        List<LeaveMonthlyReportLeaveTypeOption> leaveTypes,
        List<LeaveMonthlyReportItemResponse> items,
        long total,
        int page,
        int size) {}
