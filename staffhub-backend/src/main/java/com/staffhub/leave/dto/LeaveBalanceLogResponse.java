package com.staffhub.leave.dto;

import com.staffhub.leave.enums.LeaveBalanceChangeType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 假別額度異動流水回應 DTO。
 */
public record LeaveBalanceLogResponse(
        Long id,
        Long balanceId,
        Long employeeId,
        String employeeNo,
        String employeeName,
        Integer year,
        String leaveType,
        LeaveBalanceChangeType changeType,
        BigDecimal deltaDays,
        BigDecimal entitledAfter,
        BigDecimal pendingAfter,
        BigDecimal usedAfter,
        Long refLeaveRequestId,
        String refRequestNo,
        String reason,
        LocalDateTime createdAt,
        String createdByName) {}
