package com.staffhub.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 個人自行修改密碼請求 DTO（對應 {@code POST /api/auth/change-password}）。
 *
 * <p>密碼強度規則採方案 A（8～72 字元，至少包含英文字母與數字）。
 *
 * @param currentPassword 目前密碼
 * @param newPassword     新密碼
 */
public record ChangePasswordRequest(
        @NotBlank(message = "請輸入目前密碼")
        String currentPassword,

        @NotBlank(message = "請輸入新密碼")
        @Size(min = 8, max = 72, message = "新密碼長度須介於 8 至 72 字元之間")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "新密碼至少須包含英文字母與數字")
        String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[***REDACTED***]";
    }
}
