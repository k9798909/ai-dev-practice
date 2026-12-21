package com.staffhub.system.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 啟用／停用系統參數狀態請求 DTO（含樂觀鎖 {@code version}）。
 *
 * @param enabled 目標啟用狀態
 * @param version 樂觀鎖版本號
 */
public record UpdateSysParamStatusRequest(
        @NotNull(message = "啟用狀態為必填") Boolean enabled,
        @NotNull(message = "樂觀鎖版本號為必填") Integer version) {
}
