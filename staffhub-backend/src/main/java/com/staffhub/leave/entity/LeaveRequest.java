package com.staffhub.leave.entity;

import com.staffhub.leave.enums.LeavePeriod;
import com.staffhub.leave.enums.LeaveStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 請假單資料表實體（對應 {@code leave_requests}）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveRequest {

    private Long id;
    private String requestNo;
    private Long employeeId;
    private Long departmentId;
    private String leaveType;
    private LocalDate startDate;
    private LeavePeriod startPeriod;
    private LocalDate endDate;
    private LeavePeriod endPeriod;
    private BigDecimal totalDays;
    private String reason;
    private LeaveStatus status;
    private Long reviewerEmployeeId;
    private LocalDateTime reviewedAt;
    private String reviewComment;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
