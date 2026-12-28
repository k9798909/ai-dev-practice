package com.staffhub.leave.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 假別額度查詢回應 DTO（{@code remainingDays} 由 {@code entitledDays - usedDays - pendingDays} 即時計算）。
 */
public record LeaveBalanceResponse(
        Long id,
        Long employeeId,
        String employeeNo,
        String employeeName,
        Long departmentId,
        String departmentName,
        Integer year,
        String leaveType,
        BigDecimal entitledDays,
        BigDecimal pendingDays,
        BigDecimal usedDays,
        BigDecimal remainingDays,
        Integer version,
        LocalDateTime updatedAt) {}
