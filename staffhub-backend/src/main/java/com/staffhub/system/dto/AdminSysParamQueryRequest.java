package com.staffhub.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 後台系統參數管理分頁查詢條件 DTO。
 *
 * @param groupCode 群組代碼（選填，精確篩選）
 * @param keyword   關鍵字（選填，模糊搜尋鍵值、顯示名稱與說明）
 * @param enabled   啟用狀態篩選（選填）
 * @param page      頁碼（自 1 起算，預設 1）
 * @param size      每頁筆數（1～100，預設 20）
 */
public record AdminSysParamQueryRequest(
        @Size(max = 64, message = "群組代碼長度不可超過 64 字元") String groupCode,
        @Size(max = 64, message = "關鍵字長度不可超過 64 字元") String keyword,
        Boolean enabled,
        @Min(value = 1, message = "頁碼不可小於 1") Integer page,
        @Min(value = 1, message = "每頁筆數不可小於 1") @Max(value = 100, message = "每頁筆數不可超過 100") Integer size) {

    /**
     * 取得正規化後頁碼（預設為 1）。
     */
    public int resolvedPage() {
        return page == null ? 1 : page;
    }

    /**
     * 取得正規化後每頁筆數（預設為 20）。
     */
    public int resolvedSize() {
        return size == null ? 20 : size;
    }
}
