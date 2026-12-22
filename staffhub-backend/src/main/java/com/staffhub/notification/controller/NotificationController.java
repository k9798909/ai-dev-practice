package com.staffhub.notification.controller;

import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.notification.adapter.SseNotificationPushAdapter;
import com.staffhub.notification.dto.MarkAllReadResponse;
import com.staffhub.notification.dto.NotificationQueryRequest;
import com.staffhub.notification.dto.NotificationResponse;
import com.staffhub.notification.dto.NotificationSummaryResponse;
import com.staffhub.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 站內通知 REST 與 SSE 即時推播控制器（對應 Spec-011 與 ADR-006）。
 *
 * <p>個人信箱模型：所有已登入使用者皆可操作本人通知，{@code recipient_user_id} 一律取自當前 Session。
 */
@Tag(name = "站內通知", description = "個人站內通知摘要、列表、已讀標記與 SSE 即時推播")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final SseNotificationPushAdapter ssePushAdapter;

    @GetMapping("/summary")
    public ApiResponse<NotificationSummaryResponse> summary(Authentication authentication) {
        return ApiResponse.ok(notificationService.getSummary(requireUserId(authentication)));
    }

    @GetMapping
    public ApiResponse<PageResponse<NotificationResponse>> list(
            @Valid NotificationQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(notificationService.list(requireUserId(authentication), query));
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<NotificationResponse> markRead(@PathVariable Long id, Authentication authentication) {
        return ApiResponse.ok(notificationService.markRead(id, requireUserId(authentication)));
    }

    @PatchMapping("/read-all")
    public ApiResponse<MarkAllReadResponse> markAllRead(Authentication authentication) {
        return ApiResponse.ok(notificationService.markAllRead(requireUserId(authentication)));
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Authentication authentication) {
        return ssePushAdapter.subscribe(requireUserId(authentication));
    }

    private static Long requireUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        throw new AccessDeniedException("無法識別目前登入者帳號");
    }
}
