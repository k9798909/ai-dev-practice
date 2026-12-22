package com.staffhub.department.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.department.dto.AssignDepartmentManagerRequest;
import com.staffhub.department.dto.DepartmentManagerResponse;
import com.staffhub.department.service.DepartmentManagerService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 組織單位多主管指派 REST 控制器（對應 Spec-004 與 ADR-003）。
 */
@Tag(name = "組織架構", description = "組織單位多主管指派與解除指派")
@RestController
@RequestMapping("/api/departments/{departmentId}/managers")
@RequiredArgsConstructor
public class DepartmentManagerController {

    private final DepartmentManagerService departmentManagerService;

    /**
     * 查詢指定組織單位的主管清單（無 {@code department:read} 或 {@code department:manage} 權限者查詢已停用單位回 {@code "01"}）。
     *
     * @param departmentId   組織單位主鍵 ID
     * @param authentication 目前登入認證物件
     * @return 主管清單
     */
    @GetMapping
    public ApiResponse<List<DepartmentManagerResponse>> listManagers(
            @PathVariable("departmentId") Long departmentId, Authentication authentication) {
        boolean canViewInactive = hasDepartmentReadOrManageAuthority(authentication);
        return ApiResponse.ok(departmentManagerService.listManagers(departmentId, canViewInactive));
    }

    /**
     * 指派正／副主管至指定組織單位。
     *
     * @param departmentId   組織單位主鍵 ID
     * @param request        指派主管請求 DTO
     * @param authentication 目前登入認證物件
     * @return 新建立之主管指派紀錄
     */
    @PostMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")
    public ApiResponse<DepartmentManagerResponse> assignManager(
            @PathVariable("departmentId") Long departmentId,
            @Valid @RequestBody AssignDepartmentManagerRequest request,
            Authentication authentication) {
        DepartmentManagerResponse assigned =
                departmentManagerService.assignManager(departmentId, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("主管指派成功", assigned);
    }

    /**
     * 解除指定組織單位的單一主管指派。
     *
     * @param departmentId 組織單位主鍵 ID
     * @param employeeId   目標員工主鍵 ID
     * @return 成功空回應
     */
    @DeleteMapping("/{employeeId}")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")
    public ApiResponse<Void> removeManager(
            @PathVariable("departmentId") Long departmentId, @PathVariable("employeeId") Long employeeId) {
        departmentManagerService.removeManager(departmentId, employeeId);
        return ApiResponse.ok("主管已解除指派", null);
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
