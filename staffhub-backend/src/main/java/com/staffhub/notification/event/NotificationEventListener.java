package com.staffhub.notification.event;

import com.staffhub.notification.port.NotificationPushPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 站內通知交易後置監聽器（遵循 ADR-006）。
 *
 * <p>嚴格僅在資料庫交易 {@code AFTER_COMMIT} 後才執行 SSE 推送，避免交易 rollback 誤推假通知或佔用 DB 連線池。
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationPushPort notificationPushPort;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleNotificationCreated(NotificationCreatedEvent event) {
        notificationPushPort.pushNotification(event.recipientUserId(), event.notification());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleNotificationSync(NotificationSyncEvent event) {
        if (event.recipientUserIds() == null) {
            return;
        }
        for (Long userId : event.recipientUserIds()) {
            notificationPushPort.pushSync(userId);
        }
    }
}
