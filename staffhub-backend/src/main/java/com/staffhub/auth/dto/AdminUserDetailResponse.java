package com.staffhub.auth.dto;

import com.staffhub.auth.enums.UserStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 系統帳號詳情回應 DTO（含角色、展開後權限碼與關聯員工摘要，嚴格排除 {@code passwordHash}）。
 *
 * @param id          帳號主鍵 ID
 * @param username    登入帳號名稱
 * @param status      帳號狀態
 * @param roles       持有之角色代碼清單
 * @param permissions 透過角色展開之功能權限碼清單
 * @param employee    關聯員工摘要（未綁定員工時為 {@code null}）
 * @param lastLoginAt        最後成功登入時間
 * @param mustChangePassword 是否必須先修改密碼
 * @param failedLoginCount   連續登入失敗次數
 * @param lockedUntil        自動暫時鎖定截止時間
 * @param version            樂觀鎖版本號
 * @param createdAt          建立時間
 * @param updatedAt          最後修改時間
 */
public record AdminUserDetailResponse(
        Long id,
        String username,
        UserStatus status,
        List<String> roles,
        List<String> permissions,
        AdminUserEmployeeSummary employee,
        LocalDateTime lastLoginAt,
        boolean mustChangePassword,
        int failedLoginCount,
        LocalDateTime lockedUntil,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
