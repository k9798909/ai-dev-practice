package com.staffhub.audit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 稽核日誌分頁篩選查詢請求 DTO（排序固定為 {@code created_at DESC, id DESC}，不接受外部排序欄位）。
 */
public record AuditLogQueryRequest(
        String module,
        String action,
        String targetType,
        String targetId,
        String actorUsername,
        String traceId,
        String fieldName,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
        @Min(value = 1, message = "頁碼須大於或等於 1") Integer page,
        @Min(value = 1, message = "每頁筆數須介於 1 到 100") @Max(value = 100, message = "每頁筆數須介於 1 到 100") Integer size) {

    public int resolvedPage() {
        return page == null || page < 1 ? 1 : page;
    }

    public int resolvedSize() {
        if (size == null || size < 1) {
            return 20;
        }
        return Math.min(size, 100);
    }
}
