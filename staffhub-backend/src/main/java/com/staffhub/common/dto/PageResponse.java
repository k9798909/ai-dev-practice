package com.staffhub.common.dto;

import java.util.List;

/**
 * 全系統共用分頁回應結構（包裹於 {@code ApiResponse<PageResponse<T>>.data} 中）。
 *
 * @param items      當前頁面資料清單
 * @param page       目前頁碼（自 1 起算）
 * @param size       每頁筆數上限
 * @param total      符合條件之總筆數
 * @param totalPages 總頁數
 * @param <T>        清單項目 DTO 型別
 */
public record PageResponse<T>(List<T> items, int page, int size, long total, int totalPages) {

    /**
     * 依查詢結果與總筆數建立分頁回應物件，自動計算 {@code totalPages}。
     *
     * @param items 當前頁資料清單
     * @param page  目前頁碼（自 1 起算）
     * @param size  每頁筆數上限
     * @param total 符合條件之總筆數
     * @param <T>   清單項目 DTO 型別
     * @return 不可變分頁回應物件
     */
    public static <T> PageResponse<T> of(List<T> items, int page, int size, long total) {
        int safeSize = Math.max(size, 1);
        int totalPages = total <= 0 ? 0 : (int) ((total + safeSize - 1) / safeSize);
        return new PageResponse<>(items == null ? List.of() : List.copyOf(items), page, safeSize, total, totalPages);
    }

    /**
     * 建立空集合分頁回應（例如無資料範圍權限或篩選部門超出管轄範圍時使用）。
     *
     * @param page 目前頁碼（自 1 起算）
     * @param size 每頁筆數上限
     * @param <T>  清單項目 DTO 型別
     * @return 空分頁回應物件
     */
    public static <T> PageResponse<T> empty(int page, int size) {
        return of(List.of(), page, size, 0L);
    }
}
