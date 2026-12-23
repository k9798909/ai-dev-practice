package com.staffhub.notification.dto;

import java.util.List;

/**
 * 頂欄鈴鐺與登入後聚合提醒摘要回應 DTO。
 *
 * @param unreadCount        未讀總筆數
 * @param pendingActionCount 未讀且未結案之 {@code ACTION} 待辦筆數
 * @param unreadInfoCount    未讀之 {@code INFO} 一般通知筆數
 * @param recentItems        最近 5 筆通知
 */
public record NotificationSummaryResponse(
        long unreadCount,
        long pendingActionCount,
        long unreadInfoCount,
        List<NotificationResponse> recentItems) {}
