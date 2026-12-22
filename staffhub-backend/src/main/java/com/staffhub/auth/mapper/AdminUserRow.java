package com.staffhub.auth.mapper;

import com.staffhub.auth.enums.UserStatus;

import java.time.LocalDateTime;

/**
 * 帳號管理列表與詳情查詢內部投影（含左連關聯員工與部門摘要，嚴格排除 {@code password_hash}）。
 *
 * @param id               帳號主鍵 ID
 * @param username         登入帳號名稱
 * @param status           帳號狀態
 * @param employeeId       關聯員工主鍵 ID（未綁定時為 {@code null}）
 * @param employeeNo       關聯員工編號
 * @param employeeFullName 關聯員工姓名
 * @param departmentName   關聯員工所屬部門名稱
 * @param lastLoginAt        最後成功登入時間
 * @param mustChangePassword 是否必須先修改密碼
 * @param failedLoginCount   連續登入失敗次數
 * @param lockedUntil        自動暫時鎖定截止時間
 * @param version            樂觀鎖版本號
 * @param createdAt          建立時間
 * @param updatedAt          最後修改時間
 */
public record AdminUserRow(
        Long id,
        String username,
        UserStatus status,
        Long employeeId,
        String employeeNo,
        String employeeFullName,
        String departmentName,
        LocalDateTime lastLoginAt,
        Boolean mustChangePassword,
        Integer failedLoginCount,
        LocalDateTime lockedUntil,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
