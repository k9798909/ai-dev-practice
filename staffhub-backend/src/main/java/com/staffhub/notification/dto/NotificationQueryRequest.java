package com.staffhub.notification.dto;

import com.staffhub.notification.enums.NotificationCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 站內通知分頁查詢條件（同時相容 {@code size} 與 {@code pageSize} 查詢參數）。
 */
public record NotificationQueryRequest(
        @Min(value = 1, message = "頁碼須大於或等於 1") Integer page,
        @Min(value = 1, message = "每頁筆數須介於 1 至 100") @Max(value = 100, message = "每頁筆數須介於 1 至 100") Integer size,
        @Min(value = 1, message = "每頁筆數須介於 1 至 100") @Max(value = 100, message = "每頁筆數須介於 1 至 100") Integer pageSize,
        Boolean unreadOnly,
        NotificationCategory category) {

    public int resolvedPage() {
        return page == null ? 1 : page;
    }

    public int resolvedSize() {
        if (pageSize != null) {
            return pageSize;
        }
        return size == null ? 10 : size;
    }

    public boolean resolvedUnreadOnly() {
        return Boolean.TRUE.equals(unreadOnly);
    }
}
