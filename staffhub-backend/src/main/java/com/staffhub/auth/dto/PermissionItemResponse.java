package com.staffhub.auth.dto;

/**
 * 功能權限碼字典項目回應 DTO（對應 {@code GET /api/admin/permissions}）。
 *
 * @param id     權限主鍵 ID
 * @param code   功能權限碼（如 {@code system:admin}）
 * @param name   權限繁體中文名稱
 * @param module 所屬業務模組
 */
public record PermissionItemResponse(Long id, String code, String name, String module) {
}
