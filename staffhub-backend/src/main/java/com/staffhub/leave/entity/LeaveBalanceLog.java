package com.staffhub.leave.entity;

import com.staffhub.leave.enums.LeaveBalanceChangeType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 假別額度異動流水實體（對應 {@code leave_balance_logs}，Append-only）。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveBalanceLog {
    private Long id;
    private Long balanceId;
    private Long employeeId;
    private Integer year;
    private String leaveType;
    private LeaveBalanceChangeType changeType;
    private BigDecimal deltaDays;
    private BigDecimal entitledAfter;
    private BigDecimal pendingAfter;
    private BigDecimal usedAfter;
    private Long refLeaveRequestId;
    private String reason;
    private LocalDateTime createdAt;
    private Long createdBy;
}
