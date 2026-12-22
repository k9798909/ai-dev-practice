package com.staffhub.leave.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 撤回請假單請求 DTO（帶樂觀鎖版本號防範併發競態）。
 */
public record CancelLeaveRequest(
        @NotNull(message = "缺少樂觀鎖版本號 version") Integer version) {}
