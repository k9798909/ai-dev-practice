package com.staffhub.leave.dto;

/**
 * HR 請假月報假別動態欄位定義（取自 {@code sys_params.group_code = 'leave_type'}）。
 */
public record LeaveMonthlyReportLeaveTypeOption(String key, String label) {}
