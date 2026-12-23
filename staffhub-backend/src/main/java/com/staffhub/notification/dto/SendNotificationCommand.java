package com.staffhub.notification.dto;

import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;
import lombok.Builder;

import java.util.Objects;

/**
 * 跨模組發送站內通知命令（比照 {@code AuditLogCommand} 採 {@code @Builder}，避免長參數列表填錯順序）。
 *
 * @param recipientUserId 接收者帳號 ID（{@code users.id}；單筆 {@code send} 必填，批次 {@code sendToRecipients} 可省略）
 * @param category        模組分類（必填：{@code LEAVE} / {@code SYSTEM}）
 * @param level           通知層級（必填：{@code ACTION} / {@code INFO}）
 * @param title           通知標題（必填）
 * @param content         通知內文（必填）
 * @param targetRoute     前端點擊跳轉路由
 * @param sourceType      來源單據類型（如 {@code LEAVE_REQUEST}）
 * @param sourceId        來源單據 ID（供 {@code resolveBySource} 自動結案）
 */
@Builder
public record SendNotificationCommand(
        Long recipientUserId,
        NotificationCategory category,
        NotificationLevel level,
        String title,
        String content,
        String targetRoute,
        String sourceType,
        Long sourceId) {

    public SendNotificationCommand {
        Objects.requireNonNull(category, "通知分類 category 不可為 null");
        Objects.requireNonNull(level, "通知層級 level 不可為 null");
        Objects.requireNonNull(title, "通知標題 title 不可為 null");
        Objects.requireNonNull(content, "通知內文 content 不可為 null");
    }

    /**
     * 複製本命令並替換接收者帳號 ID（供批次發送 {@code sendToRecipients} 使用）。
     */
    public SendNotificationCommand withRecipient(Long targetUserId) {
        return new SendNotificationCommand(
                targetUserId, category, level, title, content, targetRoute, sourceType, sourceId);
    }
}
