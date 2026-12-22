package com.staffhub.leave.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.leave.dto.ApproveLeaveRequest;
import com.staffhub.leave.dto.CancelLeaveRequest;
import com.staffhub.leave.dto.CreateLeaveRequest;
import com.staffhub.leave.dto.LeaveOperatorContext;
import com.staffhub.leave.dto.LeaveQueryRequest;
import com.staffhub.leave.dto.LeaveRequestResponse;
import com.staffhub.leave.dto.RejectLeaveRequest;
import com.staffhub.leave.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 請假單自助與主管簽核 REST 控制器（對應 Spec-010 與 ADR-003）。
 */
@Tag(name = "請假管理", description = "請假單申請、本人查詢、撤回與主管簽核")
@RestController
@RequestMapping("/api/leaves")
@RequiredArgsConstructor
public class LeaveRequestController {

    private final LeaveRequestService leaveRequestService;

    @PostMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF)")
    public ApiResponse<LeaveRequestResponse> create(
            @Valid @RequestBody CreateLeaveRequest request, Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.createLeave(request, buildOperatorContext(authentication)));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF)")
    public ApiResponse<PageResponse<LeaveRequestResponse>> listMine(
            @Valid LeaveQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.listMyLeaves(query, buildOperatorContext(authentication)));
    }

    @GetMapping("/approvals")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_APPROVE)")
    public ApiResponse<PageResponse<LeaveRequestResponse>> listApprovals(
            @Valid LeaveQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.listManagerApprovals(query, buildOperatorContext(authentication)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(
            "hasAnyAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF,"
                    + " T(com.staffhub.auth.constant.PermissionCodes).LEAVE_APPROVE,"
                    + " T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<LeaveRequestResponse> getById(
            @PathVariable Long id, Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.getById(id, buildOperatorContext(authentication)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF)")
    public ApiResponse<LeaveRequestResponse> cancel(
            @PathVariable Long id,
            @Valid @RequestBody CancelLeaveRequest request,
            Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.cancelLeave(id, request, buildOperatorContext(authentication)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_APPROVE)")
    public ApiResponse<LeaveRequestResponse> approve(
            @PathVariable Long id,
            @Valid @RequestBody ApproveLeaveRequest request,
            Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.approveLeave(id, request, buildOperatorContext(authentication)));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_APPROVE)")
    public ApiResponse<LeaveRequestResponse> reject(
            @PathVariable Long id,
            @Valid @RequestBody RejectLeaveRequest request,
            Authentication authentication) {
        return ApiResponse.ok(leaveRequestService.rejectLeave(id, request, buildOperatorContext(authentication)));
    }

    static LeaveOperatorContext buildOperatorContext(Authentication authentication) {
        Long userId = extractOperatorUserId(authentication);
        boolean canSelf = hasAuthority(authentication, PermissionCodes.LEAVE_SELF);
        boolean canApprove = hasAuthority(authentication, PermissionCodes.LEAVE_APPROVE);
        boolean canReadAll = hasAuthority(authentication, PermissionCodes.LEAVE_READ);
        return new LeaveOperatorContext(userId, canSelf, canApprove, canReadAll);
    }

    private static Long extractOperatorUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }

    private static boolean hasAuthority(Authentication authentication, String authority) {
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
