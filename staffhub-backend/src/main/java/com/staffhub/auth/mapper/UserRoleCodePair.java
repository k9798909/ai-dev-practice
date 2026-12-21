package com.staffhub.auth.mapper;

/**
 * 批次查詢帳號對應角色代碼之內部投影（用於避免列表查詢 N+1）。
 *
 * @param userId   帳號主鍵 ID
 * @param roleCode 角色代碼
 */
public record UserRoleCodePair(Long userId, String roleCode) {
}
