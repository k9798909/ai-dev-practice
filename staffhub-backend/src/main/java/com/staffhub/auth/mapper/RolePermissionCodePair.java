package com.staffhub.auth.mapper;

/**
 * 批次查詢角色對應功能權限碼之內部投影（用於避免角色矩陣查詢 N+1）。
 *
 * @param roleId         角色主鍵 ID
 * @param permissionCode 功能權限碼
 */
public record RolePermissionCodePair(Long roleId, String permissionCode) {
}
