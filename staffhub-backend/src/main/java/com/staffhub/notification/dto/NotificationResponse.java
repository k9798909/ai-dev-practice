package com.staffhub.notification.dto;

import com.staffhub.notification.entity.Notification;
import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;

import java.time.LocalDateTime;

/**
 * 站內通知對外回應 DTO。
 */
public record NotificationResponse(
        Long id,
        NotificationCategory category,
        NotificationLevel level,
        String title,
        String content,
        String targetRoute,
        String sourceType,
        Long sourceId,
        boolean read,
        LocalDateTime readAt,
        LocalDateTime resolvedAt,
        LocalDateTime createdAt) {

    public static NotificationResponse from(Notification entity) {
        return new NotificationResponse(
                entity.getId(),
                entity.getCategory(),
                entity.getLevel(),
                entity.getTitle(),
                entity.getContent(),
                entity.getTargetRoute(),
                entity.getSourceType(),
                entity.getSourceId(),
                entity.getReadAt() != null,
                entity.getReadAt(),
                entity.getResolvedAt(),
                entity.getCreatedAt());
    }
}
