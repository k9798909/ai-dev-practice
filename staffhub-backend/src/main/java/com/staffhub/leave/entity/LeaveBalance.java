package com.staffhub.leave.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 員工年度假別額度主表實體（對應 {@code leave_balances}）。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveBalance {
    private Long id;
    private Long employeeId;
    private Integer year;
    private String leaveType;
    private BigDecimal entitledDays;
    private BigDecimal pendingDays;
    private BigDecimal usedDays;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;

    /**
     * 計算剩餘可用天數：{@code entitledDays - usedDays - pendingDays}。
     */
    public BigDecimal getRemainingDays() {
        BigDecimal e = entitledDays == null ? BigDecimal.ZERO : entitledDays;
        BigDecimal u = usedDays == null ? BigDecimal.ZERO : usedDays;
        BigDecimal p = pendingDays == null ? BigDecimal.ZERO : pendingDays;
        return e.subtract(u).subtract(p);
    }
}
