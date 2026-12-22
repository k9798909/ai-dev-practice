package com.staffhub.auth.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.dto.AdminUserDetailResponse;
import com.staffhub.auth.dto.AdminUserListItemResponse;
import com.staffhub.auth.dto.AdminUserQueryRequest;
import com.staffhub.auth.dto.AvailableEmployeeOptionResponse;
import com.staffhub.auth.dto.CreateAdminUserRequest;
import com.staffhub.auth.dto.ResetUserPasswordRequest;
import com.staffhub.auth.dto.UpdateUserRolesRequest;
import com.staffhub.auth.dto.UpdateUserStatusRequest;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.auth.service.AdminUserService;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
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
 * 系統管理員帳號管理 REST 控制器（對應 Spec-005 與 ADR-003）。
 *
 * <p>所有端點強制要求 {@code system:admin} 功能權限碼（引用 {@link PermissionCodes#SYSTEM_ADMIN}），
 * 操作者身分一律取自後端 {@link Authentication}，嚴禁回傳任何密碼雜湊欄位。
 */
@Tag(name = "系統帳號管理", description = "系統管理員開通帳號、狀態切換、角色指派與重設密碼")
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")
public class AdminUserController {

    private final AdminUserService adminUserService;

    /**
     * 分頁查詢全系統登入帳號清單。
     *
     * @param query 查詢與分頁條件物件
     * @return 分頁帳號清單 DTO
     */
    @GetMapping
    public ApiResponse<PageResponse<AdminUserListItemResponse>> list(@Valid AdminUserQueryRequest query) {
        return ApiResponse.ok(adminUserService.listUsers(query));
    }

    /**
     * 查詢尚未綁定登入帳號之員工清單（供開通帳號頁面下拉綁定使用）。
     *
     * @return 未綁定員工安全選項清單
     */
    @GetMapping("/available-employees")
    public ApiResponse<List<AvailableEmployeeOptionResponse>> listAvailableEmployees() {
        return ApiResponse.ok(adminUserService.listAvailableEmployees());
    }

    /**
     * 查詢單一登入帳號詳情（含角色、展開權限碼與關聯員工摘要）。
     *
     * @param id 帳號主鍵 ID
     * @return 帳號詳情 DTO
     */
    @GetMapping("/{id}")
    public ApiResponse<AdminUserDetailResponse> getById(@PathVariable("id") Long id) {
        return ApiResponse.ok(adminUserService.getUserById(id));
    }

    /**
     * 開通新系統帳號並指派角色（可選填綁定既有未綁定員工）。
     *
     * @param request        開通帳號請求 DTO
     * @param authentication 目前登入認證物件
     * @return 新建完成之帳號詳情 DTO
     */
    @PostMapping
    public ApiResponse<AdminUserDetailResponse> create(
            @Valid @RequestBody CreateAdminUserRequest request, Authentication authentication) {
        AdminUserDetailResponse created =
                adminUserService.createUser(request, extractOperatorUserId(authentication));
        return ApiResponse.ok("系統帳號開通成功", created);
    }

    /**
     * 變更帳號狀態（啟用、停用或鎖定，停用與鎖定將立即踢除活躍 Session）。
     *
     * @param id             帳號主鍵 ID
     * @param request        狀態變更請求 DTO（含樂觀鎖版本號）
     * @param authentication 目前登入認證物件
     * @return 更新完成之帳號詳情 DTO
     */
    @PatchMapping("/{id}/status")
    public ApiResponse<AdminUserDetailResponse> updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            Authentication authentication) {
        AdminUserDetailResponse updated =
                adminUserService.updateUserStatus(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("帳號狀態已更新", updated);
    }

    /**
     * 更新帳號持有之角色集合（異動後將立即踢除該帳號活躍 Session）。
     *
     * @param id             帳號主鍵 ID
     * @param request        角色指派請求 DTO（含樂觀鎖版本號）
     * @param authentication 目前登入認證物件
     * @return 更新完成之帳號詳情 DTO
     */
    @PutMapping("/{id}/roles")
    public ApiResponse<AdminUserDetailResponse> updateRoles(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateUserRolesRequest request,
            Authentication authentication) {
        AdminUserDetailResponse updated =
                adminUserService.updateUserRoles(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("帳號角色已更新", updated);
    }

    /**
     * 重設目標帳號登入密碼（重設後立即踢除該帳號全部活躍 Session）。
     *
     * @param id             帳號主鍵 ID
     * @param request        重設密碼請求 DTO（含樂觀鎖版本號）
     * @param authentication 目前登入認證物件
     * @return 更新完成之帳號詳情 DTO
     */
    @PatchMapping("/{id}/password")
    public ApiResponse<AdminUserDetailResponse> resetPassword(
            @PathVariable("id") Long id,
            @Valid @RequestBody ResetUserPasswordRequest request,
            Authentication authentication) {
        AdminUserDetailResponse updated =
                adminUserService.resetUserPassword(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("帳號密碼已重設", updated);
    }

    /**
     * 提前解除帳號的自動暫時鎖定（清零連續登入失敗次數與暫時鎖定時間）。
     *
     * @param id             帳號主鍵 ID
     * @param authentication 目前登入認證物件
     * @return 更新完成之帳號詳情 DTO
     */
    @PostMapping("/{id}/unlock")
    public ApiResponse<AdminUserDetailResponse> unlock(
            @PathVariable("id") Long id, Authentication authentication) {
        AdminUserDetailResponse updated =
                adminUserService.unlockUser(id, extractOperatorUserId(authentication));
        return ApiResponse.ok("已解除帳號暫時鎖定", updated);
    }

    private static Long extractOperatorUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        throw new IllegalStateException("無法取得操作者帳號身分");
    }
}
