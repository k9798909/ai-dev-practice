package com.staffhub.notification.event;

import java.util.Set;

/**
 * 通知狀態同步事件（於交易 {@code AFTER_COMMIT} 後向受影響使用者推送 SSE {@code sync} 事件）。
 */
public record NotificationSyncEvent(Set<Long> recipientUserIds) {}
