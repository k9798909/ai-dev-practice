package com.staffhub.notification.dto;

import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;

/**
 * 跨模組發送站內通知命令。
 *
 * @param recipientUserId 接收者帳號 ID（{@code users.id}）
 * @param category        模組分類（{@code LEAVE} / {@code SYSTEM}）
 * @param level           通知層級（{@code ACTION} / {@code INFO}）
 * @param title           通知標題
 * @param content         通知內文
 * @param targetRoute     前端點擊跳轉路由
 * @param sourceType      來源單據類型（如 {@code LEAVE_REQUEST}）
 * @param sourceId        來源單據 ID（供 {@code resolveBySource} 自動結案）
 */
public record SendNotificationCommand(
        Long recipientUserId,
        NotificationCategory category,
        NotificationLevel level,
        String title,
        String content,
        String targetRoute,
        String sourceType,
        Long sourceId) {}
