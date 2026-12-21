package com.staffhub.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 編輯系統參數請求 DTO（含樂觀鎖 {@code version}；系統參數禁止更改 {@code groupCode} 與 {@code paramKey}）。
 *
 * @param groupCode   群組代碼
 * @param paramKey    參數鍵值
 * @param paramLabel  繁體中文顯示名稱
 * @param sortOrder   排序值
 * @param description 用途說明（選填）
 * @param version     樂觀鎖版本號
 */
public record UpdateSysParamRequest(
        @NotBlank(message = "群組代碼為必填")
                @Pattern(regexp = "^[a-z0-9][a-z0-9_-]{1,63}$", message = "群組代碼僅允許小寫英數字、底線與連字號（長度 2～64）")
                String groupCode,
        @NotBlank(message = "參數鍵值為必填")
                @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$", message = "參數鍵值僅允許英數字、底線、連字號與點（長度 1～64）")
                String paramKey,
        @NotBlank(message = "顯示名稱為必填") @Size(max = 120, message = "顯示名稱長度不可超過 120 字元") String paramLabel,
        @Min(value = 0, message = "排序值不可小於 0") @Max(value = 9999, message = "排序值不可超過 9999") Integer sortOrder,
        @Size(max = 255, message = "說明長度不可超過 255 字元") String description,
        @NotNull(message = "樂觀鎖版本號為必填") Integer version) {
}
