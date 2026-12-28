package com.staffhub.leave.controller;

import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.leave.dto.AdjustLeaveBalanceRequest;
import com.staffhub.leave.dto.BatchInitLeaveBalanceRequest;
import com.staffhub.leave.dto.BatchInitLeaveBalanceResult;
import com.staffhub.leave.dto.LeaveBalanceLogResponse;
import com.staffhub.leave.dto.LeaveBalanceQueryRequest;
import com.staffhub.leave.dto.LeaveBalanceResponse;
import com.staffhub.leave.service.LeaveBalanceService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人資假別額度管理控制器（對應 Spec-013）。
 */
@Tag(name = "人資假別額度管理", description = "全公司假別額度查詢、單筆調整、批次初始化與異動流水")
@RestController
@RequestMapping("/api/hr/leave-balances")
@RequiredArgsConstructor
public class HrLeaveBalanceController {

    private final LeaveBalanceService leaveBalanceService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<PageResponse<LeaveBalanceResponse>> listAll(@Valid LeaveBalanceQueryRequest query) {
        return ApiResponse.ok(leaveBalanceService.listAllForHr(query));
    }

    @GetMapping("/{id}/logs")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<PageResponse<LeaveBalanceLogResponse>> listLogs(
            @PathVariable Long id,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(leaveBalanceService.listLogsForHr(id, page, size));
    }

    @PostMapping("/adjust")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_MANAGE)")
    public ApiResponse<LeaveBalanceResponse> adjust(
            @Valid @RequestBody AdjustLeaveBalanceRequest request, Authentication authentication) {
        return ApiResponse.ok(leaveBalanceService.adjustBalance(request, extractUserId(authentication)));
    }

    @PostMapping("/batch-init")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_MANAGE)")
    public ApiResponse<BatchInitLeaveBalanceResult> batchInit(
            @Valid @RequestBody BatchInitLeaveBalanceRequest request, Authentication authentication) {
        return ApiResponse.ok(leaveBalanceService.batchInitBalances(request, extractUserId(authentication)));
    }

    private static Long extractUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }
}
