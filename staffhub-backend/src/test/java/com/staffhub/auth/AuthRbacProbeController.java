package com.staffhub.auth;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.common.api.ApiResponse;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Spec-002 RBAC 權限碼授權整合測試專用探針控制器。
 */
@TestComponent
@RestController
@RequestMapping("/api/test/rbac")
public class AuthRbacProbeController {

    /**
     * 僅允許具備 {@code employee:write} 權限碼者存取的探針端點（對應 AC-9 / Spec-006）。
     *
     * @return 成功信封
     */
    @PreAuthorize("hasAuthority('" + PermissionCodes.EMPLOYEE_WRITE + "')")
    @GetMapping("/employee-write")
    public ApiResponse<String> employeeWriteOnly() {
        return ApiResponse.ok("employee-write-granted");
    }

    /**
     * 驗證 {@code ROLE_IT_ADMIN} 相容授權的探針端點。
     *
     * @return 成功信封
     */
    @PreAuthorize("hasRole('IT_ADMIN')")
    @GetMapping("/admin-role")
    public ApiResponse<String> adminRoleOnly() {
        return ApiResponse.ok("admin-role-granted");
    }
}
