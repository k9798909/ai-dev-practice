package com.staffhub.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增系統參數請求 DTO（{@code is_system} 由後端強制設為 {@code false}）。
 *
 * @param groupCode   群組代碼（小寫英數、底線或連字號，2～64 字元）
 * @param paramKey    參數鍵值（英數、底線、連字號或點，1～64 字元）
 * @param paramLabel  繁體中文顯示名稱
 * @param sortOrder   排序值（預設 0）
 * @param description 用途說明（選填）
 */
public record CreateSysParamRequest(
        @NotBlank(message = "群組代碼為必填")
                @Pattern(regexp = "^[a-z0-9][a-z0-9_-]{1,63}$", message = "群組代碼僅允許小寫英數字、底線與連字號（長度 2～64）")
                String groupCode,
        @NotBlank(message = "參數鍵值為必填")
                @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$", message = "參數鍵值僅允許英數字、底線、連字號與點（長度 1～64）")
                String paramKey,
        @NotBlank(message = "顯示名稱為必填") @Size(max = 120, message = "顯示名稱長度不可超過 120 字元") String paramLabel,
        @Min(value = 0, message = "排序值不可小於 0") @Max(value = 9999, message = "排序值不可超過 9999") Integer sortOrder,
        @Size(max = 255, message = "說明長度不可超過 255 字元") String description) {
}
