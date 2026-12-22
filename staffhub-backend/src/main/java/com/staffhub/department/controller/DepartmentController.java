package com.staffhub.department.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.department.dto.CreateDepartmentRequest;
import com.staffhub.department.dto.DepartmentResponse;
import com.staffhub.department.dto.DepartmentTreeNodeResponse;
import com.staffhub.department.dto.UpdateDepartmentRequest;
import com.staffhub.department.dto.UpdateDepartmentStatusRequest;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.service.DepartmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 組織部門樹 REST 控制器（對應 Spec-003 與 ADR-003）。
 *
 * <p>所有寫入與狀態變更端點皆強制以 {@link PermissionCodes#DEPARTMENT_MANAGE} 進行後端授權控管，
 * 操作者身分一律從後端 {@link Authentication} 取得，絕不信任前端傳入的使用者識別碼。
 */
@Tag(name = "組織架構", description = "公司→處→組階層樹查詢、新增、編輯與啟停")
@RestController
@RequestMapping("/api/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    /**
     * 查詢組織部門樹。
     *
     * <p>已登入使用者皆可呼叫；無 {@code department:read} 或 {@code department:manage} 權限者即使帶入 {@code includeInactive=true}，
     * 後端仍強制僅回傳 {@code ACTIVE} 節點。
     *
     * @param includeInactive 是否包含已停用組織單位（預設 {@code false}）
     * @param authentication  Spring Security 注入之目前登入認證物件
     * @return 組織部門樹頂層節點清單
     */
    @GetMapping("/tree")
    public ApiResponse<List<DepartmentTreeNodeResponse>> getTree(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive,
            Authentication authentication) {
        boolean canViewInactive = hasDepartmentReadOrManageAuthority(authentication);
        return ApiResponse.ok(departmentService.getDepartmentTree(includeInactive, canViewInactive));
    }

    /**
     * 查詢單一組織單位詳情。
     *
     * <p>無 {@code department:read} 或 {@code department:manage} 權限者查詢已停用單位時回傳 {@code status = "01"}（查無資料）。
     *
     * @param id             組織單位主鍵 ID
     * @param authentication Spring Security 注入之目前登入認證物件
     * @return 單一組織單位詳情 DTO
     */
    @GetMapping("/{id}")
    public ApiResponse<DepartmentResponse> getById(@PathVariable("id") Long id, Authentication authentication) {
        boolean canViewInactive = hasDepartmentReadOrManageAuthority(authentication);
        return ApiResponse.ok(departmentService.getDepartmentById(id, canViewInactive));
    }

    /**
     * 新增組織單位（公司／處／組）。
     *
     * @param request        新增請求 DTO
     * @param authentication Spring Security 注入之目前登入認證物件
     * @return 新建完成之組織單位詳情 DTO
     */
    @PostMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")
    public ApiResponse<DepartmentResponse> create(
            @Valid @RequestBody CreateDepartmentRequest request, Authentication authentication) {
        DepartmentResponse created =
                departmentService.createDepartment(request, extractOperatorUserId(authentication));
        return ApiResponse.ok("組織單位建立成功", created);
    }

    /**
     * 編輯組織單位名稱、代碼與同層上層歸屬（須帶入 {@code version} 樂觀鎖）。
     *
     * @param id             組織單位主鍵 ID
     * @param request        編輯請求 DTO
     * @param authentication Spring Security 注入之目前登入認證物件
     * @return 更新完成之組織單位詳情 DTO
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")
    public ApiResponse<DepartmentResponse> update(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateDepartmentRequest request,
            Authentication authentication) {
        DepartmentResponse updated =
                departmentService.updateDepartment(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("組織單位更新成功", updated);
    }

    /**
     * 停用或重新啟用組織單位（須帶入 {@code version} 樂觀鎖）。
     *
     * @param id             組織單位主鍵 ID
     * @param request        狀態變更請求 DTO
     * @param authentication Spring Security 注入之目前登入認證物件
     * @return 狀態更新完成之組織單位詳情 DTO
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")
    public ApiResponse<DepartmentResponse> updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateDepartmentStatusRequest request,
            Authentication authentication) {
        DepartmentResponse updated =
                departmentService.updateDepartmentStatus(id, request, extractOperatorUserId(authentication));
        String message = (request.status() == DepartmentStatus.INACTIVE) ? "組織單位已停用" : "組織單位已重新啟用";
        return ApiResponse.ok(message, updated);
    }

    private boolean hasDepartmentReadOrManageAuthority(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            String code = authority.getAuthority();
            if (PermissionCodes.DEPARTMENT_READ.equals(code) || PermissionCodes.DEPARTMENT_MANAGE.equals(code)) {
                return true;
            }
        }
        return false;
    }

    private Long extractOperatorUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }
}
