package com.staffhub.auth.entity;

import com.staffhub.auth.enums.UserStatus;

import java.time.LocalDateTime;

/**
 * 對應 {@code users} 資料表的不可變查詢模型。
 *
 * <p>僅供後端認證與權限服務內部讀取使用，嚴禁直接作為 Controller 對外回傳 DTO，以免外洩 {@code passwordHash}。
 *
 * @param id           帳號技術主鍵 ID
 * @param username     登入帳號
 * @param passwordHash BCrypt 密碼雜湊值（僅供認證比對，嚴禁輸出至 DTO 或日誌）
 * @param status       帳號安全狀態
 * @param lastLoginAt  最後成功登入時間（台灣時間 {@code Asia/Taipei}，尚未登入過時為 {@code null}）
 * @param version      樂觀鎖版本號
 * @param createdAt    資料建立時間（台灣時間 {@code Asia/Taipei}）
 * @param updatedAt    最後修改時間（台灣時間 {@code Asia/Taipei}）
 */
public record UserRecord(
        Long id,
        String username,
        String passwordHash,
        UserStatus status,
        LocalDateTime lastLoginAt,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /**
     * 覆寫字串表示法，避免誤記日誌時洩漏 {@code passwordHash}。
     *
     * @return 遮蔽密碼雜湊後的摘要字串
     */
    @Override
    public String toString() {
        return "UserRecord[id=" + id + ", username=" + username + ", status=" + status + ", lastLoginAt="
                + lastLoginAt + "]";
    }
}
