package com.staffhub.system.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 切換選單節點啟用或顯示狀態請求 DTO（對應 {@code PATCH /api/admin/menus/{id}/status}）。
 */
public record UpdateMenuStatusRequest(
        Boolean enabled,
        Boolean visible,
        @NotNull(message = "缺少樂觀鎖版本號")
        Integer version) {}
