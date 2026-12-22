package com.staffhub.leave.dto;

import com.staffhub.audit.annotation.AuditField;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 請假單操作稽核快照（搭配 {@link AuditField} 白名單反射寫入 {@code audit_log_details}）。
 */
public record LeaveAuditSnapshot(
        @AuditField("請假單號") String requestNo,
        @AuditField("假別") String leaveType,
        @AuditField("起始日期") LocalDate startDate,
        @AuditField("起始時段") String startPeriod,
        @AuditField("結束日期") LocalDate endDate,
        @AuditField("結束時段") String endPeriod,
        @AuditField("請假天數") BigDecimal totalDays,
        @AuditField("請假事由") String reason,
        @AuditField("狀態") String status,
        @AuditField("簽核意見") String reviewComment) {}
