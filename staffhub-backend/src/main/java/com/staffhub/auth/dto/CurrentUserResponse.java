package com.staffhub.auth.dto;

import com.staffhub.auth.enums.UserStatus;

import java.util.List;

/**
 * 目前已登入使用者身分、角色與細粒度功能權限碼回應 DTO（對應 {@code POST /api/auth/login} 與 {@code GET /api/auth/me}）。
 *
 * <p>嚴格排除 {@code passwordHash} 等機密欄位，僅對外提供前端介面初始化與權限控管所需的非機密身分資料。
 *
 * @param id                 帳號主鍵 ID
 * @param username           登入帳號名稱
 * @param status             目前帳號狀態
 * @param roles              已指派的角色代碼清單
 * @param permissions        擁有的細粒度功能權限碼清單
 * @param mustChangePassword 是否必須先修改密碼
 */
public record CurrentUserResponse(
        Long id,
        String username,
        UserStatus status,
        List<String> roles,
        List<String> permissions,
        boolean mustChangePassword) {

    /**
     * 相容建構子（預設 {@code mustChangePassword = false}）。
     */
    public CurrentUserResponse(
            Long id, String username, UserStatus status, List<String> roles, List<String> permissions) {
        this(id, username, status, roles, permissions, false);
    }

    /**
     * 正規化角色與權限集合為不可變清單，防止呼叫端修改回應內容。
     */
    public CurrentUserResponse {
        roles = (roles == null) ? List.of() : roles;
        permissions = (permissions == null) ? List.of() : permissions;
    }
}
