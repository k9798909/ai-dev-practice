package com.staffhub.system.dto;

/**
 * 公開字典查詢回傳之單筆下拉選項 DTO（對應 {@code GET /api/params?groups=...}）。
 *
 * @param key       參數鍵值
 * @param label     繁體中文顯示名稱
 * @param sortOrder 排序值
 */
public record ParamOptionResponse(String key, String label, int sortOrder) {
}
