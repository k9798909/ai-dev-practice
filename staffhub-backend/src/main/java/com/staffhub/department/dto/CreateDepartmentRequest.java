package com.staffhub.department.dto;

import com.staffhub.department.enums.DepartmentUnitType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * 新增組織單位請求 DTO（對應 {@code POST /api/departments}）。
 *
 * <p>於建構階段即先對 {@code code} 執行前後去空白與轉大寫、對 {@code name} 執行去空白，
 * 使 Bean Validation 直接針對正規化後的數值驗證並回傳精準的欄位錯誤明細（{@code status = "02"}）。
 *
 * @param code     組織代碼（2～32 碼大寫英數、{@code -}、{@code _}，須以英數字開頭）
 * @param name     組織單位名稱（1～100 字元）
 * @param unitType 組織層級（建立後不可修改）
 * @param parentId 上層組織單位 ID（{@code COMPANY} 必須為 {@code null}）
 */
public record CreateDepartmentRequest(
        @NotBlank(message = "組織代碼不可為空")
        @Pattern(
                regexp = "^[A-Z0-9][A-Z0-9_-]{1,31}$",
                message = "組織代碼須為 2 至 32 碼英數字、連字號（-）或底線（_），且須以英數字開頭")
        String code,

        @NotBlank(message = "組織名稱不可為空")
        @Size(max = 100, message = "組織名稱長度不可超過 100 字元")
        String name,

        @NotNull(message = "組織層級不可為空")
        DepartmentUnitType unitType,

        Long parentId) {

    /**
     * 正規化輸入字串：空白字串轉為 {@code null} 以單純觸發 {@code @NotBlank}，非空 {@code code} 轉大寫。
     */
    public CreateDepartmentRequest {
        if (code != null) {
            String trimmed = code.trim();
            code = trimmed.isEmpty() ? null : trimmed.toUpperCase(Locale.ROOT);
        }
        if (name != null) {
            String trimmed = name.trim();
            name = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
