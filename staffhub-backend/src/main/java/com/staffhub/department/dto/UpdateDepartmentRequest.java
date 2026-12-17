package com.staffhub.department.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * 編輯組織單位請求 DTO（對應 {@code PUT /api/departments/{id}}）。
 *
 * <p>依 Spec-003 業務規範，組織單位建立後不允許變更 {@code unitType}，故本 DTO 刻意不提供層級欄位；
 * 更新時須帶入目前 {@code version} 進行樂觀鎖防覆蓋檢核。
 *
 * @param code     組織代碼（2～32 碼大寫英數、{@code -}、{@code _}，須以英數字開頭）
 * @param name     組織單位名稱（1～100 字元）
 * @param parentId 上層組織單位 ID（{@code COMPANY} 必須為 {@code null}，同層搬移時須指向合法且運作中的父單位）
 * @param version  目前樂觀鎖版本號
 */
public record UpdateDepartmentRequest(
        @NotBlank(message = "組織代碼不可為空")
        @Pattern(
                regexp = "^[A-Z0-9][A-Z0-9_-]{1,31}$",
                message = "組織代碼須為 2 至 32 碼英數字、連字號（-）或底線（_），且須以英數字開頭")
        String code,

        @NotBlank(message = "組織名稱不可為空")
        @Size(max = 100, message = "組織名稱長度不可超過 100 字元")
        String name,

        Long parentId,

        @NotNull(message = "版本號不可為空")
        @Min(value = 0, message = "版本號格式不正確")
        Long version) {

    /**
     * 正規化輸入字串：空白字串轉為 {@code null} 以單純觸發 {@code @NotBlank}，非空 {@code code} 轉大寫。
     */
    public UpdateDepartmentRequest {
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
