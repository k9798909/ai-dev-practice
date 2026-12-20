package com.staffhub.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 管理員更新角色功能權限碼請求 DTO（對應 {@code PUT /api/admin/roles/{id}/permissions}）。
 *
 * @param permissionCodes 新的完整功能權限碼清單（不可為 {@code null}，可為空清單，但 {@code ADMIN} 必含 {@code system:admin}）
 */
public record UpdateRolePermissionsRequest(
        @NotNull(message = "權限碼清單不可為空") List<@NotBlank(message = "權限碼不可為空") String> permissionCodes) {
}
