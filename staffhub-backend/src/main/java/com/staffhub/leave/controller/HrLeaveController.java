package com.staffhub.leave.controller;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.leave.dto.LeaveMonthlyReportQueryRequest;
import com.staffhub.leave.dto.LeaveMonthlyReportResponse;
import com.staffhub.leave.dto.LeaveQueryRequest;
import com.staffhub.leave.dto.LeaveRequestResponse;
import com.staffhub.leave.service.LeaveMonthlyReportService;
import com.staffhub.leave.service.LeaveRequestService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 人資全公司請假單唯讀查詢與月報匯出控制器（與主管簽核權限隔離，落實 SoD）。
 */
@Tag(name = "人資假單查詢", description = "人資全公司請假單唯讀查詢與月報匯出")
@RestController
@RequestMapping("/api/hr/leaves")
@RequiredArgsConstructor
public class HrLeaveController {

    private static final MediaType CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final LeaveRequestService leaveRequestService;
    private final LeaveMonthlyReportService leaveMonthlyReportService;

    @GetMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<PageResponse<LeaveRequestResponse>> listAll(
            @Valid LeaveQueryRequest query, Authentication authentication) {
        return ApiResponse.ok(
                leaveRequestService.listAllForHr(query, LeaveRequestController.buildOperatorContext(authentication)));
    }

    @GetMapping("/monthly-report")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ApiResponse<LeaveMonthlyReportResponse> getMonthlyReport(@Valid LeaveMonthlyReportQueryRequest query) {
        return ApiResponse.ok(leaveMonthlyReportService.getMonthlyReport(query));
    }

    @GetMapping("/monthly-report/export")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).LEAVE_READ)")
    public ResponseEntity<byte[]> exportMonthlyReportCsv(@Valid LeaveMonthlyReportQueryRequest query) {
        LeaveMonthlyReportService.ExportedCsv exported = leaveMonthlyReportService.exportMonthlyReportCsv(query);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(CSV_UTF8);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(exported.filename(), StandardCharsets.UTF_8).build());
        return ResponseEntity.ok().headers(headers).body(exported.content());
    }
}
