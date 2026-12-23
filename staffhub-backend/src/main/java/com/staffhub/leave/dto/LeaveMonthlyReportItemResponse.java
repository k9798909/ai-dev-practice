package com.staffhub.leave.dto;

import com.staffhub.employee.enums.EmploymentStatus;

import java.math.BigDecimal;
import java.util.Map;

/**
 * HR 請假月報單一員工彙總列（對應 Spec-012）。
 */
public record LeaveMonthlyReportItemResponse(
        Long employeeId,
        String employeeNo,
        String employeeName,
        Long departmentId,
        String departmentName,
        EmploymentStatus employmentStatus,
        BigDecimal approvedTotalDays,
        int approvedCount,
        BigDecimal pendingDays,
        int pendingCount,
        Map<String, BigDecimal> daysByType) {}
