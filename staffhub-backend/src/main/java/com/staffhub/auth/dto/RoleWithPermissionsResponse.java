package com.staffhub.auth.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 角色與其綁定功能權限碼矩陣回應 DTO（對應 {@code GET /api/admin/roles} 與更新回應）。
 *
 * @param id              角色主鍵 ID
 * @param code            角色代碼（如 {@code ADMIN}、{@code HR}）
 * @param name            角色繁體中文顯示名稱
 * @param description     角色職責說明
 * @param permissionCodes 該角色目前綁定之功能權限碼清單
 * @param updatedAt       最後修改時間
 */
public record RoleWithPermissionsResponse(
        Long id,
        String code,
        String name,
        String description,
        List<String> permissionCodes,
        LocalDateTime updatedAt) {
}
