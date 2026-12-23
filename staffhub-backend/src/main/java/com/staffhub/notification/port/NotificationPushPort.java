package com.staffhub.notification.port;

import com.staffhub.notification.dto.NotificationResponse;

/**
 * 站內通知即時推播埠介面（遵循 ADR-006）。
 *
 * <p>單體階段由 {@code SseNotificationPushAdapter} 以記憶體內 {@code SseEmitter} 實作；
 * 未來多節點水平擴展時僅需替換實作（如 PostgreSQL {@code LISTEN/NOTIFY} 或 Redis Pub/Sub）。
 */
public interface NotificationPushPort {

    /**
     * 向指定使用者推送新通知事件（SSE event: {@code notification}）。
     *
     * @param recipientUserId 接收者帳號 ID
     * @param notification    通知回應 DTO
     */
    void pushNotification(Long recipientUserId, NotificationResponse notification);

    /**
     * 向指定使用者推送狀態同步事件（SSE event: {@code sync}），驅動前端刷新未讀摘要。
     *
     * @param recipientUserId 接收者帳號 ID
     */
    void pushSync(Long recipientUserId);
}
