package com.staffhub.auth.dto;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.auth.enums.UserStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 系統帳號詳情回應 DTO（含角色、展開後權限碼與關聯員工摘要，嚴格排除 {@code passwordHash}）。
 *
 * @param id                 帳號主鍵 ID
 * @param username           登入帳號名稱
 * @param status             帳號狀態
 * @param roles              持有之角色代碼清單
 * @param permissions        透過角色展開之功能權限碼清單
 * @param employee           關聯員工摘要（未綁定員工時為 {@code null}）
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
        @AuditField("登入帳號") String username,
        @AuditField("狀態") UserStatus status,
        @AuditField("持有角色") List<String> roles,
        @AuditField("功能權限碼") List<String> permissions,
        @AuditField("關聯員工") AdminUserEmployeeSummary employee,
        LocalDateTime lastLoginAt,
        boolean mustChangePassword,
        @AuditField("連續登入失敗次數") int failedLoginCount,
        @AuditField("鎖定截止時間") LocalDateTime lockedUntil,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
