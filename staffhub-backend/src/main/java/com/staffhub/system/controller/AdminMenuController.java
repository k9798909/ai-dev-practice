package com.staffhub.system.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.system.dto.AdminMenuTreeNodeResponse;
import com.staffhub.system.dto.CreateMenuRequest;
import com.staffhub.system.dto.UpdateMenuRequest;
import com.staffhub.system.dto.UpdateMenuStatusRequest;
import com.staffhub.system.service.MenuService;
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
 * 系統管理員動態選單維護 REST 控制器（對應 Spec-006 與 ADR-003）。
 *
 * <p>所有端點強制要求 {@code system:admin} 功能權限碼（引用 {@link PermissionCodes#SYSTEM_ADMIN}）；
 * 未登入回傳 {@code HTTP 401}，無權限回傳 {@code HTTP 403}。
 */
@Tag(name = "選單管理", description = "後台動態選單樹維護")
@RestController
@RequestMapping("/api/admin/menus")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")
public class AdminMenuController {

    private final MenuService menuService;

    /**
     * 查詢全系統完整選單樹（含已停用與隱藏節點）。
     *
     * @return 完整樹狀選單清單
     */
    @GetMapping
    public ApiResponse<List<AdminMenuTreeNodeResponse>> listTree() {
        return ApiResponse.ok(menuService.getAdminMenuTree());
    }

    /**
     * 新增目錄（{@code DIR}）或頁面（{@code MENU}）選單節點。
     *
     * @param request        新增請求 DTO
     * @param authentication 目前登入認證物件
     * @return 新增後之節點 DTO
     */
    @PostMapping
    public ApiResponse<AdminMenuTreeNodeResponse> create(
            @Valid @RequestBody CreateMenuRequest request, Authentication authentication) {
        return ApiResponse.ok("新增選單成功", menuService.createMenu(request, extractUserId(authentication)));
    }

    /**
     * 編輯選單節點（含樂觀鎖與 BFS 防環檢查）。
     *
     * @param id             選單主鍵 ID
     * @param request        編輯請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新後之節點 DTO
     */
    @PutMapping("/{id}")
    public ApiResponse<AdminMenuTreeNodeResponse> update(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateMenuRequest request,
            Authentication authentication) {
        return ApiResponse.ok("更新選單成功", menuService.updateMenu(id, request, extractUserId(authentication)));
    }

    /**
     * 切換選單節點啟用或顯示狀態（必帶 {@code version}；保護核心入口防鎖死）。
     *
     * @param id             選單主鍵 ID
     * @param request        狀態切換請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新後之節點 DTO
     */
    @PatchMapping("/{id}/status")
    public ApiResponse<AdminMenuTreeNodeResponse> updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateMenuStatusRequest request,
            Authentication authentication) {
        return ApiResponse.ok("更新狀態成功", menuService.updateStatus(id, request, extractUserId(authentication)));
    }

    /**
     * 刪除自訂選單節點（若尚有子節點或 {@code is_system = TRUE} 則拒絕）。
     *
     * @param id 選單主鍵 ID
     * @return 成功信封（{@code data = null}）
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") Long id) {
        menuService.deleteMenu(id);
        return ApiResponse.ok("刪除選單成功", null);
    }

    private static Long extractUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }
}
