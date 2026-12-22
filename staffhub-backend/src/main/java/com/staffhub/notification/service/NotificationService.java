package com.staffhub.notification.service;

import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.notification.dto.MarkAllReadResponse;
import com.staffhub.notification.dto.NotificationQueryRequest;
import com.staffhub.notification.dto.NotificationResponse;
import com.staffhub.notification.dto.NotificationSummaryResponse;
import com.staffhub.notification.dto.SendNotificationCommand;
import com.staffhub.notification.entity.Notification;
import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;
import com.staffhub.notification.event.NotificationCreatedEvent;
import com.staffhub.notification.event.NotificationSyncEvent;
import com.staffhub.notification.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 站內通知跨模組共用門面服務（對應 Spec-011 與 ADR-006）。
 *
 * <p>核心原則：
 * <ul>
 *   <li>{@link #send} 預設加入呼叫端交易（{@code REQUIRED}），確保通知與業務單據強一致持久化。</li>
 *   <li>所有推播皆透過 {@link ApplicationEventPublisher} 發布，交由 {@code AFTER_COMMIT} 監聽器推送 SSE。</li>
 *   <li>個人通知查詢／已讀嚴格限定 {@code recipient_user_id == 本人}，防 IDOR。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final int RECENT_LIMIT = 5;

    private final NotificationMapper notificationMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 寫入單筆站內通知並於交易提交後觸發 SSE 推播。
     */
    @Transactional
    public NotificationResponse send(SendNotificationCommand command) {
        Notification entity = Notification.builder()
                .recipientUserId(command.recipientUserId())
                .category(command.category())
                .level(command.level())
                .title(command.title())
                .content(command.content())
                .targetRoute(command.targetRoute())
                .sourceType(command.sourceType())
                .sourceId(command.sourceId())
                .build();
        notificationMapper.insert(entity);

        Notification saved = notificationMapper.findById(entity.getId()).orElse(entity);
        NotificationResponse response = NotificationResponse.from(saved);
        eventPublisher.publishEvent(new NotificationCreatedEvent(saved.getRecipientUserId(), response));
        return response;
    }

    /**
     * 批次向多位接收者（自動去重）發送相同內容之站內通知。
     */
    @Transactional
    public void sendToRecipients(
            Collection<Long> recipientUserIds,
            NotificationCategory category,
            NotificationLevel level,
            String title,
            String content,
            String targetRoute,
            String sourceType,
            Long sourceId) {
        if (recipientUserIds == null || recipientUserIds.isEmpty()) {
            return;
        }
        Set<Long> uniqueIds = new LinkedHashSet<>(recipientUserIds);
        for (Long recipientUserId : uniqueIds) {
            if (recipientUserId == null) {
                continue;
            }
            send(new SendNotificationCommand(
                    recipientUserId, category, level, title, content, targetRoute, sourceType, sourceId));
        }
    }

    /**
     * 依來源單據自動結案所有未結案的 {@code ACTION} 通知，並於提交後推播 SSE {@code sync} 事件。
     *
     * @param sourceType 來源單據類型（如 {@code LEAVE_REQUEST}）
     * @param sourceId   來源單據 ID
     * @return 受影響並結案之通知筆數
     */
    @Transactional
    public int resolveBySource(String sourceType, Long sourceId) {
        if (sourceType == null || sourceType.isBlank() || sourceId == null) {
            return 0;
        }
        List<Long> recipientIds = notificationMapper.findUnresolvedActionRecipientIdsBySource(sourceType, sourceId);
        if (recipientIds == null || recipientIds.isEmpty()) {
            return 0;
        }
        int resolvedCount = notificationMapper.resolveActionsBySource(sourceType, sourceId);
        if (resolvedCount > 0) {
            eventPublisher.publishEvent(new NotificationSyncEvent(Set.copyOf(recipientIds)));
        }
        return resolvedCount;
    }

    /**
     * 查詢本人通知摘要（未讀總數、待辦 ACTION 數、未讀 INFO 數、最近 5 筆）。
     */
    @Transactional(readOnly = true)
    public NotificationSummaryResponse getSummary(Long recipientUserId) {
        long unreadCount = notificationMapper.countUnread(recipientUserId);
        long pendingActionCount = notificationMapper.countPendingActions(recipientUserId);
        long unreadInfoCount = notificationMapper.countUnreadInfos(recipientUserId);
        List<NotificationResponse> recentItems = notificationMapper.findRecent(recipientUserId, RECENT_LIMIT).stream()
                .map(NotificationResponse::from)
                .toList();
        return new NotificationSummaryResponse(unreadCount, pendingActionCount, unreadInfoCount, recentItems);
    }

    /**
     * 分頁查詢本人站內通知清單。
     */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long recipientUserId, NotificationQueryRequest query) {
        int safePage = query.resolvedPage();
        int safeSize = query.resolvedSize();
        boolean unreadOnly = query.resolvedUnreadOnly();
        long total = notificationMapper.countList(recipientUserId, unreadOnly, query.category());
        if (total == 0L) {
            return PageResponse.empty(safePage, safeSize);
        }
        int offset = (safePage - 1) * safeSize;
        List<NotificationResponse> items = notificationMapper
                .findList(recipientUserId, unreadOnly, query.category(), offset, safeSize)
                .stream()
                .map(NotificationResponse::from)
                .toList();
        return PageResponse.of(items, safePage, safeSize, total);
    }

    /**
     * 單筆標記已讀（嚴格防 IDOR：非本人或不存在一律回傳 404）。
     */
    @Transactional
    public NotificationResponse markRead(Long id, Long recipientUserId) {
        int updated = notificationMapper.markReadByIdAndRecipient(id, recipientUserId);
        Notification entity = notificationMapper
                .findById(id)
                .filter(n -> recipientUserId.equals(n.getRecipientUserId()))
                .orElseThrow(() -> new ResourceNotFoundException("查無此通知紀錄"));

        if (updated > 0) {
            eventPublisher.publishEvent(new NotificationSyncEvent(Set.of(recipientUserId)));
        }
        return NotificationResponse.from(entity);
    }

    /**
     * 將本人所有未讀通知標記為已讀。
     */
    @Transactional
    public MarkAllReadResponse markAllRead(Long recipientUserId) {
        int updated = notificationMapper.markAllReadByRecipient(recipientUserId);
        if (updated > 0) {
            eventPublisher.publishEvent(new NotificationSyncEvent(Set.of(recipientUserId)));
        }
        return new MarkAllReadResponse(updated);
    }
}
