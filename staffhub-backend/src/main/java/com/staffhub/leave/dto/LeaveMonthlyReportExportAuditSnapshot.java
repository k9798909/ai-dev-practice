package com.staffhub.leave.dto;

import com.staffhub.audit.annotation.AuditField;

/**
 * HR 請假月報 CSV 匯出稽核快照（供 {@code audit_log_details} 中文明細查詢）。
 */
public record LeaveMonthlyReportExportAuditSnapshot(
        @AuditField("統計月份") String month,
        @AuditField("部門 ID") Long departmentId,
        @AuditField("關鍵字") String keyword,
        @AuditField("出勤分類") String attendance,
        @AuditField("匯出筆數") Integer rowCount) {}
