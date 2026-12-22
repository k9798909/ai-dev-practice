package com.staffhub.leave.dto;

import com.staffhub.leave.enums.LeavePeriod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 送出請假單請求 DTO（不允許前端指定 {@code employeeId}、{@code departmentId}、{@code totalDays} 或 {@code status}）。
 */
public record CreateLeaveRequest(
        @NotBlank(message = "請選擇假別") @Size(max = 32, message = "假別代碼長度不可超過 32 字元") String leaveType,
        @NotNull(message = "請選擇起始日期") LocalDate startDate,
        @NotNull(message = "請選擇起始時段") LeavePeriod startPeriod,
        @NotNull(message = "請選擇結束日期") LocalDate endDate,
        @NotNull(message = "請選擇結束時段") LeavePeriod endPeriod,
        @NotBlank(message = "請填寫請假事由") @Size(max = 500, message = "請假事由長度不可超過 500 字元") String reason) {}
