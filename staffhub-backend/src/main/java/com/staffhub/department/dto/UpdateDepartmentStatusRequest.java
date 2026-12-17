package com.staffhub.department.dto;

import com.staffhub.department.enums.DepartmentStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 停用或重新啟用組織單位請求 DTO（對應 {@code PATCH /api/departments/{id}/status}）。
 *
 * @param status  目標業務狀態（{@code ACTIVE} 或 {@code INACTIVE}）
 * @param version 目前樂觀鎖版本號
 */
public record UpdateDepartmentStatusRequest(
        @NotNull(message = "目標狀態不可為空")
        DepartmentStatus status,

        @NotNull(message = "版本號不可為空")
        @Min(value = 0, message = "版本號格式不正確")
        Long version) {
}
