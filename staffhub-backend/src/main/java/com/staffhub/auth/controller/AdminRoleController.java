package com.staffhub.auth.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.dto.PermissionItemResponse;
import com.staffhub.auth.dto.RoleWithPermissionsResponse;
import com.staffhub.auth.dto.UpdateRolePermissionsRequest;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.auth.service.AdminRoleService;
import com.staffhub.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 系統管理員角色與權限矩陣 REST 控制器（對應 Spec-005 與 ADR-003）。
 *
 * <p>所有端點強制要求 {@code system:admin} 功能權限碼（引用 {@link PermissionCodes#SYSTEM_ADMIN}）。
 */
@Tag(name = "角色與權限管理", description = "系統角色與功能權限碼矩陣查詢與更新")
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")
public class AdminRoleController {

    private final AdminRoleService adminRoleService;

    /**
     * 查詢全系統角色及其目前綁定之功能權限碼清單。
     *
     * @return 角色與權限矩陣清單
     */
    @GetMapping("/roles")
    public ApiResponse<List<RoleWithPermissionsResponse>> listRoles() {
        return ApiResponse.ok(adminRoleService.listRolesWithPermissions());
    }

    /**
     * 查詢全系統既定功能權限碼字典。
     *
     * @return 功能權限碼字典清單
     */
    @GetMapping("/permissions")
    public ApiResponse<List<PermissionItemResponse>> listPermissions() {
        return ApiResponse.ok(adminRoleService.listPermissions());
    }

    /**
     * 更新指定角色之功能權限碼並立即踢除持有該角色帳號之活躍 Session。
     *
     * @param id             角色主鍵 ID
     * @param request        更新權限請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新完成之角色與權限矩陣 DTO
     */
    @PutMapping("/roles/{id}/permissions")
    public ApiResponse<RoleWithPermissionsResponse> updateRolePermissions(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateRolePermissionsRequest request,
            Authentication authentication) {
        RoleWithPermissionsResponse updated =
                adminRoleService.updateRolePermissions(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("角色權限已更新", updated);
    }

    private static Long extractOperatorUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        throw new IllegalStateException("無法取得操作者帳號身分");
    }
}
