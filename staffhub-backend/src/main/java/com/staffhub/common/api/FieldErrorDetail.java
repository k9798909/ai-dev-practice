package com.staffhub.common.api;

/**
 * 單筆欄位驗證錯誤明細，用於 {@link ApiResponse#errors()} 陣列元素。
 *
 * @param field   驗證失敗的欄位或參數名稱
 * @param message 對應的驗證失敗說明文字
 */
public record FieldErrorDetail(String field, String message) {
}
