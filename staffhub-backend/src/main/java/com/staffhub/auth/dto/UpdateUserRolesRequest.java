package com.staffhub.auth.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 管理員指派帳號角色請求 DTO（對應 {@code PUT /api/admin/users/{id}/roles}）。
 *
 * @param roleCodes 新的完整角色代碼清單（至少 1 個）
 * @param version   樂觀鎖版本號
 */
public record UpdateUserRolesRequest(
        @NotEmpty(message = "至少須指派一個角色") List<@NotBlank(message = "角色代碼不可為空") String> roleCodes,
        @NotNull(message = "版本號不可為空") @Min(value = 0, message = "版本號不可為負數") Long version) {
}
