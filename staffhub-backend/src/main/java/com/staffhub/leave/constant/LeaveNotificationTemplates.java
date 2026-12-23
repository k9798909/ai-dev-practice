package com.staffhub.leave.constant;

import com.staffhub.notification.dto.SendNotificationCommand;
import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;

/**
 * 請假模組站內通知範本（集中管理 {@code sourceType}、標題、內文格式與跳轉路由，避免魔術字串散落於 Service）。
 */
public final class LeaveNotificationTemplates {

    public static final String SOURCE_TYPE = "LEAVE_REQUEST";
    private static final String APPROVALS_ROUTE = "/leaves/approvals";
    private static final String DETAIL_ROUTE_PATTERN = "/leaves/%d";
    private static final int MAX_CONTENT_LENGTH = 500;

    private LeaveNotificationTemplates() {}

    /**
     * 送出請假單待主管審核之 {@code ACTION} 通知範本。
     */
    public static SendNotificationCommand pendingApproval(
            Long leaveId, String applicantName, String leaveTypeLabel, String daysText) {
        return SendNotificationCommand.builder()
                .category(NotificationCategory.LEAVE)
                .level(NotificationLevel.ACTION)
                .title("新的請假單待審核")
                .content(truncate("%s 申請 %s（%s 天）".formatted(applicantName, leaveTypeLabel, daysText)))
                .targetRoute(APPROVALS_ROUTE)
                .sourceType(SOURCE_TYPE)
                .sourceId(leaveId)
                .build();
    }

    /**
     * 請假單已核准之 {@code INFO} 結果通知範本。
     */
    public static SendNotificationCommand approved(Long recipientUserId, Long leaveId, String requestNo) {
        return SendNotificationCommand.builder()
                .recipientUserId(recipientUserId)
                .category(NotificationCategory.LEAVE)
                .level(NotificationLevel.INFO)
                .title("請假單已核准")
                .content(truncate("您的請假單（%s）已核准".formatted(requestNo)))
                .targetRoute(DETAIL_ROUTE_PATTERN.formatted(leaveId))
                .sourceType(SOURCE_TYPE)
                .sourceId(leaveId)
                .build();
    }

    /**
     * 請假單已駁回之 {@code INFO} 結果通知範本。
     */
    public static SendNotificationCommand rejected(
            Long recipientUserId, Long leaveId, String requestNo, String reviewComment) {
        String content = "您的請假單（%s）已駁回".formatted(requestNo);
        if (reviewComment != null && !reviewComment.isBlank()) {
            content = content + "：" + reviewComment;
        }
        return SendNotificationCommand.builder()
                .recipientUserId(recipientUserId)
                .category(NotificationCategory.LEAVE)
                .level(NotificationLevel.INFO)
                .title("請假單已駁回")
                .content(truncate(content))
                .targetRoute(DETAIL_ROUTE_PATTERN.formatted(leaveId))
                .sourceType(SOURCE_TYPE)
                .sourceId(leaveId)
                .build();
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_CONTENT_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_CONTENT_LENGTH);
    }
}
