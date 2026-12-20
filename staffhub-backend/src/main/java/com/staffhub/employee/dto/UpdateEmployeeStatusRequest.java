package com.staffhub.employee.dto;

import com.staffhub.employee.enums.EmploymentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;

/**
 * 變更員工在職狀態請求 DTO（強制攜帶 {@code version} 樂觀鎖版本號）。
 *
 * @param employmentStatus 目標在職狀態（ACTIVE / ON_LEAVE / RESIGNED）
 * @param resignDate       離職日期（轉為 {@code RESIGNED} 時必填，其餘狀態須為 {@code null}）
 * @param version          預期樂觀鎖版本號
 */
public record UpdateEmployeeStatusRequest(
        @NotNull(message = "請選擇目標在職狀態") EmploymentStatus employmentStatus,
        LocalDate resignDate,
        @NotNull(message = "缺少版本號，請重新整理後再試")
        @PositiveOrZero(message = "版本號不可為負數")
        Long version) {
}
