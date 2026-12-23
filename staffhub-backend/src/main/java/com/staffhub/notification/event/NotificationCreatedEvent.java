package com.staffhub.notification.event;

import com.staffhub.notification.dto.NotificationResponse;

/**
 * 站內通知寫入成功事件（於交易 {@code AFTER_COMMIT} 後推送 SSE {@code notification} 事件）。
 */
public record NotificationCreatedEvent(Long recipientUserId, NotificationResponse notification) {}
