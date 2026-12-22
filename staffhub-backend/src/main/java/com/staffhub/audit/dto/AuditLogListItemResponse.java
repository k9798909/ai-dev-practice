package com.staffhub.audit.dto;

import java.time.LocalDateTime;

/**
 * 稽核日誌列表摘要回應 DTO（不含巨量 {@code beforeData} / {@code afterData} 快照）。
 */
public record AuditLogListItemResponse(
        Long id,
        String traceId,
        Long actorUserId,
        String actorUsername,
        String module,
        String moduleLabel,
        String action,
        String actionLabel,
        String targetType,
        String targetId,
        String targetLabel,
        String ipAddress,
        LocalDateTime createdAt) {
}
