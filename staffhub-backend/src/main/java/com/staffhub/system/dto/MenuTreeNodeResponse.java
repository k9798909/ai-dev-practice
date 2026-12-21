package com.staffhub.system.dto;

import java.util.List;

/**
 * 提供已登入使用者渲染側邊欄與麵包屑之樹狀選單節點 DTO（對應 {@code GET /api/auth/menus}）。
 */
public record MenuTreeNodeResponse(
        Long id,
        String code,
        String title,
        String menuType,
        String path,
        String iconKey,
        Integer sortOrder,
        List<MenuTreeNodeResponse> children) {}
