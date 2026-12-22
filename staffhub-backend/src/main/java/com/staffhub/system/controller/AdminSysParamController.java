package com.staffhub.system.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.system.dto.AdminSysParamQueryRequest;
import com.staffhub.system.dto.CreateSysParamRequest;
import com.staffhub.system.dto.SysParamResponse;
import com.staffhub.system.dto.UpdateSysParamRequest;
import com.staffhub.system.dto.UpdateSysParamStatusRequest;
import com.staffhub.system.service.SysParamService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 系統管理員參數維護 REST 控制器（對應 Spec-005 與 ADR-003）。
 *
 * <p>所有端點強制要求 {@code system:admin} 功能權限碼（引用 {@link PermissionCodes#SYSTEM_ADMIN}）；
 * 未登入回傳 {@code HTTP 401}，無權限回傳 {@code HTTP 403}。
 */
@Tag(name = "系統參數維護", description = "後台系統參數與字典維護")
@RestController
@RequestMapping("/api/admin/params")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")
public class AdminSysParamController {

    private final SysParamService sysParamService;

    /**
     * 分頁查詢系統參數清單（含已停用與系統核心參數）。
     *
     * @param query 查詢與分頁條件
     * @return 分頁系統參數 DTO
     */
    @GetMapping
    public ApiResponse<PageResponse<SysParamResponse>> list(@Valid AdminSysParamQueryRequest query) {
        return ApiResponse.ok(sysParamService.listAdminParams(query));
    }

    /**
     * 查詢全表既有 {@code group_code} 清單（供管理頁篩選下拉使用）。
     *
     * @return 群組代碼升冪清單
     */
    @GetMapping("/groups")
    public ApiResponse<List<String>> listGroups() {
        return ApiResponse.ok(sysParamService.listGroupCodes());
    }

    /**
     * 新增自訂系統參數（{@code is_system} 由後端強制設為 {@code false}）。
     *
     * @param request        新增請求 DTO
     * @param authentication 目前登入認證物件
     * @return 新增後之參數 DTO
     */
    @PostMapping
    public ApiResponse<SysParamResponse> create(
            @Valid @RequestBody CreateSysParamRequest request, Authentication authentication) {
        return ApiResponse.ok("新增參數成功", sysParamService.createParam(request, extractUserId(authentication)));
    }

    /**
     * 編輯系統參數內容（含樂觀鎖與 {@code is_system} 防改鍵值保護）。
     *
     * @param id             參數主鍵 ID
     * @param request        編輯請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新後之參數 DTO
     */
    @PutMapping("/{id}")
    public ApiResponse<SysParamResponse> update(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateSysParamRequest request,
            Authentication authentication) {
        return ApiResponse.ok(
                "更新參數成功", sysParamService.updateParam(id, request, extractUserId(authentication)));
    }

    /**
     * 切換系統參數啟用狀態（{@code is_system = true} 禁止停用）。
     *
     * @param id             參數主鍵 ID
     * @param request        啟停請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新後之參數 DTO
     */
    @PatchMapping("/{id}/status")
    public ApiResponse<SysParamResponse> updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateSysParamStatusRequest request,
            Authentication authentication) {
        return ApiResponse.ok(
                "更新狀態成功", sysParamService.updateStatus(id, request, extractUserId(authentication)));
    }

    /**
     * 刪除自訂系統參數（{@code is_system = true} 禁止刪除）。
     *
     * @param id 參數主鍵 ID
     * @return 成功信封（{@code data = null}）
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") Long id) {
        sysParamService.deleteParam(id);
        return ApiResponse.ok("刪除參數成功", null);
    }

    private static Long extractUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }
}
