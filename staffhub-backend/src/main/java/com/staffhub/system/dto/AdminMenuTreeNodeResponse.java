package com.staffhub.system.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 提供系統管理員維護使用之完整選單樹節點 DTO（含停用與隱藏項目，對應 {@code /api/admin/menus}）。
 */
public record AdminMenuTreeNodeResponse(
        Long id,
        Long parentId,
        String code,
        String title,
        String menuType,
        String path,
        String iconKey,
        String requiredAnyPermissions,
        Integer sortOrder,
        Boolean visible,
        Boolean enabled,
        Boolean isSystem,
        Integer version,
        LocalDateTime updatedAt,
        List<AdminMenuTreeNodeResponse> children) {}
