package com.staffhub.audit.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 稽核日誌詳情回應 DTO（含已脫敏之變更前／後快照與扁平 Diff 明細）。
 */
public record AuditLogDetailResponse(
        Long id,
        String traceId,
        Long actorUserId,
        String actorUsername,
        String module,
        String action,
        String targetType,
        String targetId,
        String targetLabel,
        String ipAddress,
        LocalDateTime createdAt,
        Object beforeData,
        Object afterData,
        List<AuditFieldChange> changedFields) {
}
