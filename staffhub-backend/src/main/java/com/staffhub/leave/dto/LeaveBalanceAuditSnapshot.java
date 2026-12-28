package com.staffhub.leave.dto;

import com.staffhub.audit.annotation.AuditField;

import java.math.BigDecimal;

/**
 * 假別額度操作稽核快照（搭配 {@link AuditField} 白名單反射寫入 {@code audit_log_details}）。
 */
public record LeaveBalanceAuditSnapshot(
        @AuditField("年度") Integer year,
        @AuditField("假別") String leaveType,
        @AuditField("核給天數") BigDecimal entitledDays,
        @AuditField("預佔天數") BigDecimal pendingDays,
        @AuditField("已用天數") BigDecimal usedDays,
        @AuditField("調整原因") String reason) {}
