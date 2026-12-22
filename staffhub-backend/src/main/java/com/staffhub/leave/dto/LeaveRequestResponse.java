package com.staffhub.leave.dto;

import com.staffhub.leave.enums.LeavePeriod;
import com.staffhub.leave.enums.LeaveStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 請假單對外回應 DTO（包含申請人與簽核主管快照名稱，不暴露內部敏感欄位）。
 */
public record LeaveRequestResponse(
        Long id,
        String requestNo,
        Long employeeId,
        String employeeNo,
        String employeeName,
        Long departmentId,
        String departmentName,
        String leaveType,
        LocalDate startDate,
        LeavePeriod startPeriod,
        LocalDate endDate,
        LeavePeriod endPeriod,
        BigDecimal totalDays,
        String reason,
        LeaveStatus status,
        Long reviewerEmployeeId,
        String reviewerName,
        LocalDateTime reviewedAt,
        String reviewComment,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {}
