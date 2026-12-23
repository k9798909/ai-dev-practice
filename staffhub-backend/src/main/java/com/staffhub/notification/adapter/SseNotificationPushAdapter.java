package com.staffhub.notification.adapter;

import com.staffhub.notification.dto.NotificationResponse;
import com.staffhub.notification.port.NotificationPushPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 單機記憶體內 SSE 站內通知推播配接器（遵循 ADR-006）。
 *
 * <p>支援同帳號多分頁訂閱，具備 30 分鐘逾時與定時心跳（heartbeat）死連線清理機制。
 */
@Slf4j
@Component
public class SseNotificationPushAdapter implements NotificationPushPort {

    private static final long SSE_TIMEOUT_MS = 30L * 60L * 1000L;
    private static final String EVENT_NOTIFICATION = "notification";
    private static final String EVENT_SYNC = "sync";
    private static final String EVENT_HEARTBEAT = "heartbeat";

    private final ConcurrentHashMap<Long, Set<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();

    /**
     * 為目前登入者建立並註冊一筆新的 SSE 連線。
     *
     * @param userId 目前登入者帳號 ID（嚴格取自 Session，防 IDOR）
     * @return 已註冊清理回呼之 {@link SseEmitter}
     */
    public SseEmitter subscribe(Long userId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        Set<SseEmitter> userEmitters = emittersByUser.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>());
        userEmitters.add(emitter);

        Runnable cleanup = () -> removeEmitter(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        // 立即發送一筆 heartbeat 事件確認串流建立並避免代理伺服器緩衝
        if (!sendSafe(userId, emitter, EVENT_HEARTBEAT, Map.of("ok", true))) {
            cleanup.run();
        }
        return emitter;
    }

    @Override
    public void pushNotification(Long recipientUserId, NotificationResponse notification) {
        if (recipientUserId == null || notification == null) {
            return;
        }
        broadcast(recipientUserId, EVENT_NOTIFICATION, notification);
    }

    @Override
    public void pushSync(Long recipientUserId) {
        if (recipientUserId == null) {
            return;
        }
        broadcast(recipientUserId, EVENT_SYNC, Map.of("ok", true));
    }

    /**
     * 定時發送 SSE 心跳事件並清理已斷線的死連線。
     */
    @Scheduled(fixedRate = 25_000L)
    public void sendHeartbeats() {
        if (emittersByUser.isEmpty()) {
            return;
        }
        for (Map.Entry<Long, Set<SseEmitter>> entry : emittersByUser.entrySet()) {
            Long userId = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                sendSafe(userId, emitter, EVENT_HEARTBEAT, Map.of("ok", true));
            }
        }
    }

    /**
     * 取得指定使用者目前在線之 SSE 連線數（供測試與觀測）。
     */
    public int activeConnectionCount(Long userId) {
        Set<SseEmitter> emitters = emittersByUser.get(userId);
        return emitters == null ? 0 : emitters.size();
    }

    private void broadcast(Long userId, String eventName, Object payload) {
        Set<SseEmitter> emitters = emittersByUser.get(userId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            sendSafe(userId, emitter, eventName, payload);
        }
    }

    private boolean sendSafe(Long userId, SseEmitter emitter, String eventName, Object payload) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload, MediaType.APPLICATION_JSON));
            return true;
        } catch (IOException | IllegalStateException ex) {
            log.debug("SSE 推播失敗，移除連線（userId={}, event={}）：{}", userId, eventName, ex.getMessage());
            removeEmitter(userId, emitter);
            try {
                emitter.completeWithError(ex);
            } catch (IllegalStateException ignored) {
                // 連線已關閉
            }
            return false;
        }
    }

    private void removeEmitter(Long userId, SseEmitter emitter) {
        emittersByUser.computeIfPresent(userId, (key, set) -> {
            set.remove(emitter);
            return set.isEmpty() ? null : set;
        });
    }
}
