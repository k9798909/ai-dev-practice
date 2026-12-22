package com.staffhub.leave.controller;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.leave.dto.LeaveQueryRequest;
import com.staffhub.leave.dto.LeaveRequestResponse;
import com.staffhub.leave.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人資全公司請假單唯讀查詢控制器（與主管簽核權限隔離，落實 SoD）。
 */
@Tag(name = "人資假單查詢", description = "人資全公司請假單唯讀查詢")
@RestController
@RequestMapping("/api/hr/leaves")
@RequiredArgsConstructor
public class HrLeaveController {

    private final LeaveRequestService leaveRequestService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<PageResponse<LeaveRequestResponse>> listAll(
            @Valid LeaveQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(
                leaveRequestService.listAllForHr(query, LeaveRequestController.buildOperatorContext(authentication)));
    }
}
