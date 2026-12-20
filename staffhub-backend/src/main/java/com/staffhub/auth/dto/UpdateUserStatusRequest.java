package com.staffhub.auth.dto;

import com.staffhub.auth.enums.UserStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 管理員變更帳號狀態請求 DTO（對應 {@code PATCH /api/admin/users/{id}/status}）。
 *
 * @param status  目標帳號狀態（{@code ACTIVE}、{@code DISABLED} 或 {@code LOCKED}）
 * @param version 樂觀鎖版本號
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "帳號狀態不可為空") UserStatus status,
        @NotNull(message = "版本號不可為空") @Min(value = 0, message = "版本號不可為負數") Long version) {
}
