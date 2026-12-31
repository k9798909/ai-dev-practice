package com.staffhub.auth.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 管理員重設帳號密碼請求 DTO（對應 {@code PATCH /api/admin/users/{id}/password}）。
 *
 * <p>密碼強度規則與 {@link ChangePasswordRequest} 對齊（8～72 字元，至少包含英文字母與數字），
 * 並覆寫 {@link #toString()} 遮罩新密碼欄位，防止日誌意外洩漏明文密碼。
 *
 * @param newPassword 新登入密碼（8～72 字元，至少包含英文字母與數字）
 * @param version     樂觀鎖版本號
 */
public record ResetUserPasswordRequest(
        @NotBlank(message = "新密碼不可為空")
        @Size(min = 8, max = 72, message = "密碼長度須介於 8 到 72 字元")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "新密碼至少須包含英文字母與數字")
                String newPassword,
        @NotNull(message = "版本號不可為空") @Min(value = 0, message = "版本號不可為負數") Long version) {

    /**
     * 遮罩新密碼欄位，防止日誌意外洩漏明文密碼。
     *
     * @return 不含明文密碼的摘要字串
     */
    @Override
    public String toString() {
        return "ResetUserPasswordRequest[newPassword=****, version=" + version + "]";
    }
}
