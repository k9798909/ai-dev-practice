package com.staffhub.leave.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 主管核准請假單請求 DTO（{@code reviewComment} 選填）。
 */
public record ApproveLeaveRequest(
        @NotNull(message = "缺少樂觀鎖版本號 version") Integer version,
        @Size(max = 500, message = "簽核意見長度不可超過 500 字元") String reviewComment) {}
