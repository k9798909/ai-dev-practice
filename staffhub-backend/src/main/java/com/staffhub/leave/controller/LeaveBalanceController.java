package com.staffhub.leave.controller;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 員工本人與主管團隊假別額度查詢控制器（對應 Spec-013）。
 */
@Tag(name = "假別額度", description = "本人假別額度查詢與主管團隊額度查詢")
@RestController
@RequestMapping("/api/leaves/balances")
@RequiredArgsConstructor
public class LeaveBalanceController {

    private final LeaveBalanceService leaveBalanceService;

    @GetMapping("/me")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF)")
    public ApiResponse<List<LeaveBalanceResponse>> listMine(
            @RequestParam(required = false) Integer year, Authentication authentication) {
        return ApiResponse.ok(
                leaveBalanceService.listMyBalances(year, LeaveRequestController.buildOperatorContext(authentication)));
    }

    @GetMapping("/me/logs")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_SELF)")
    public ApiResponse<PageResponse<LeaveBalanceLogResponse>> listMyLogs(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Authentication authentication) {
        return ApiResponse.ok(leaveBalanceService.listMyLogs(
                year, page, size, LeaveRequestController.buildOperatorContext(authentication)));
    }

    @GetMapping("/team")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_APPROVE)")
    public ApiResponse<PageResponse<LeaveBalanceResponse>> listTeam(
            @Valid LeaveBalanceQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(leaveBalanceService.listTeamBalances(
                query, LeaveRequestController.buildOperatorContext(authentication)));
    }
}
