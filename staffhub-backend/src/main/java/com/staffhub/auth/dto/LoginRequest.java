package com.staffhub.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 帳號密碼登入請求 DTO（對應 {@code POST /api/auth/login}）。
 *
 * @param username 登入帳號（不可為空或純空白，長度上限 64 字元，對齊 {@code users.username}）
 * @param password 登入密碼（不可為空或純空白，長度上限 72 字元，對齊 BCrypt 輸入上限）
 */
public record LoginRequest(
        @NotBlank(message = "帳號不可為空") @Size(max = 64, message = "帳號長度不可超過 64 字元") String username,
        @NotBlank(message = "密碼不可為空") @Size(max = 72, message = "密碼長度不可超過 72 字元") String password) {

    /**
     * 覆寫字串表示法以遮蔽密碼明文，避免除錯或錯誤日誌意外洩漏憑證。
     *
     * @return 遮蔽密碼後的登入請求摘要
     */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=[PROTECTED]]";
    }
}
