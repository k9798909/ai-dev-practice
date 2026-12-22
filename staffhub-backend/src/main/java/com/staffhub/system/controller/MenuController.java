package com.staffhub.system.controller;

import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.system.dto.MenuTreeNodeResponse;
import com.staffhub.system.service.MenuService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.List;

/**
 * 已登入使用者動態選單查詢控制器（對應 Spec-006）。
 *
 * <p>本端點須登入（未登入由 Spring Security 回傳 {@code HTTP 401}），並依後端
 * {@code SecurityContext} 內之即時權限碼過濾並自動裁剪空目錄。
 */
@Tag(name = "動態選單", description = "已登入使用者側邊欄動態選單查詢")
@RestController
@RequestMapping("/api/auth/menus")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    /**
     * 取得目前登入者可見之動態選單樹（僅含 {@code enabled = TRUE} 且 {@code visible = TRUE} 節點）。
     *
     * @param authentication Spring Security 注入之目前登入認證物件
     * @return 樹狀選單節點清單
     */
    @GetMapping
    public ApiResponse<List<MenuTreeNodeResponse>> getCurrentUserMenus(Authentication authentication) {
        Collection<String> permissions = List.of();
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            permissions = principal.getPermissions();
        }
        return ApiResponse.ok(menuService.getUserMenuTree(permissions));
    }
}
