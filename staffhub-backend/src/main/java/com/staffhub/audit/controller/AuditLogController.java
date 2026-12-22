package com.staffhub.audit.controller;

import com.staffhub.audit.dto.AuditLogDetailResponse;
import com.staffhub.audit.dto.AuditLogListItemResponse;
import com.staffhub.audit.dto.AuditLogQueryRequest;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作稽核日誌查詢 REST 控制器（對應 Spec-007 與 ADR-003）。
 *
 * <p>嚴格 Append-only：僅提供 {@code GET} 查詢端點，無任何修改／刪除端點；
 * 並以獨立權限碼 {@code audit:read} 把關（與 {@code system:admin} 解耦）。
 */
@Tag(name = "操作稽核日誌", description = "唯讀查詢系統關鍵異動稽核紀錄與變更前後快照 Diff")
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).AUDIT_READ)")
public class AuditLogController {

    private final AuditLogService auditLogService;

    /**
     * 分頁查詢操作稽核日誌摘要清單。
     *
     * @param query 篩選與分頁條件
     * @return 分頁稽核摘要 DTO
     */
    @Operation(summary = "分頁查詢稽核日誌", description = "依模組、動作、操作者、追蹤碼或時間區間篩選稽核紀錄摘要")
    @GetMapping
    public ApiResponse<PageResponse<AuditLogListItemResponse>> list(@Valid AuditLogQueryRequest query) {
        return ApiResponse.ok(auditLogService.listLogs(query));
    }

    /**
     * 查詢單筆操作稽核日誌詳情（含已脫敏之變更前後快照與 {@code changedFields}）。
     *
     * @param id 稽核日誌主鍵 ID
     * @return 稽核日誌詳情 DTO
     */
    @Operation(summary = "查詢單筆稽核日誌詳情", description = "回傳已脫敏之 beforeData、afterData 與欄位差異清單")
    @GetMapping("/{id}")
    public ApiResponse<AuditLogDetailResponse> getById(@PathVariable("id") Long id) {
        return ApiResponse.ok(auditLogService.getLogById(id));
    }
}
