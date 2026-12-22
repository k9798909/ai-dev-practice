package com.staffhub.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

/**
 * 管理員開通新系統帳號請求 DTO（對應 {@code POST /api/admin/users}）。
 *
 * <p>{@code username} 僅移除前後空白且絕不靜默轉小寫，大寫字元將由正則驗證直接拒絕；
 * 覆寫 {@link #toString()} 以避免任何框架或除錯日誌意外輸出明文密碼。
 *
 * @param username        登入帳號（3～64 字元，僅允許小寫英數字、{@code .}、{@code -}、{@code _}，開頭須為小寫英數字）
 * @param initialPassword 初始登入密碼（8～72 字元，不可全空白）
 * @param roleCodes       指派之角色代碼清單（至少 1 個）
 * @param employeeId      選填綁定之既有未綁定員工主鍵 ID
 */
public record CreateAdminUserRequest(
        @NotBlank(message = "登入帳號不可為空")
                @Pattern(
                        regexp = "^[a-z0-9][a-z0-9._-]{2,63}$",
                        message = "登入帳號須為 3～64 字元，僅允許小寫英數字、.、-、_，且開頭須為小寫英數字")
                String username,
        @NotBlank(message = "初始密碼不可為空") @Size(min = 8, max = 72, message = "密碼長度須介於 8 到 72 字元")
                String initialPassword,
        @NotEmpty(message = "至少須指派一個角色") List<@NotBlank(message = "角色代碼不可為空") String> roleCodes,
        Long employeeId) {

    /**
     * 僅針對 {@code username} 去除前後空白（保留大小寫以利驗證拒絕大寫字元）。
     */
    public CreateAdminUserRequest {
        username = StringUtils.trim(username);
    }

    /**
     * 遮罩初始密碼欄位，防止日誌意外洩漏明文密碼。
     *
     * @return 不含明文密碼的摘要字串
     */
    @Override
    public String toString() {
        return "CreateAdminUserRequest[username=" + username + ", initialPassword=****, roleCodes=" + roleCodes
                + ", employeeId=" + employeeId + "]";
    }
}
