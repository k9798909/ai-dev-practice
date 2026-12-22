package com.staffhub.leave.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 主管退回請假單請求 DTO（{@code reviewComment} 必填）。
 */
public record RejectLeaveRequest(
        @NotNull(message = "缺少樂觀鎖版本號 version") Integer version,
        @NotBlank(message = "退回時必須填寫簽核意見") @Size(max = 500, message = "簽核意見長度不可超過 500 字元")
                String reviewComment) {}
