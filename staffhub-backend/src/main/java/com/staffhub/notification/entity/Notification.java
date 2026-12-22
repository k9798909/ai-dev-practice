package com.staffhub.notification.entity;

import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 站內通知資料表實體（對應 {@code notifications}）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Notification {

    private Long id;
    private Long recipientUserId;
    private NotificationCategory category;
    private NotificationLevel level;
    private String title;
    private String content;
    private String targetRoute;
    private String sourceType;
    private Long sourceId;
    private LocalDateTime readAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime createdAt;
}
