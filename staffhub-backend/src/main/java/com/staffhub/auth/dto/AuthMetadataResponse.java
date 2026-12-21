package com.staffhub.auth.dto;

import java.util.List;

/**
 * 角色與權限中文 Metadata 同步回應 DTO（對應 {@code GET /api/auth/metadata}）。
 *
 * <p>僅包含非機密之角色與權限字典資訊，供前端登入後同步顯示名稱與說明，避免硬編碼過時文案。
 *
 * @param roles       全系統角色字典清單
 * @param permissions 全系統功能權限碼字典清單
 */
public record AuthMetadataResponse(List<RoleMetadataItem> roles, List<PermissionMetadataItem> permissions) {

    /**
     * 角色顯示字典項目。
     *
     * @param code        角色代碼（如 {@code IT_ADMIN}）
     * @param name        角色中文名稱
     * @param description 角色職責說明
     */
    public record RoleMetadataItem(String code, String name, String description) {
    }

    /**
     * 權限碼顯示字典項目。
     *
     * @param code        功能權限碼（如 {@code employee:self}）
     * @param name        權限中文名稱
     * @param description 權限說明（對應後端權限模組或說明文字）
     */
    public record PermissionMetadataItem(String code, String name, String description) {
    }
}
