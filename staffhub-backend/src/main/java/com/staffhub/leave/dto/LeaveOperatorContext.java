package com.staffhub.leave.dto;

/**
 * 請假模組操作者身分與權限上下文（一律由後端 {@code Authentication} 解析，禁止由前端傳入）。
 */
public record LeaveOperatorContext(
        Long userId,
        boolean canSelf,
        boolean canApprove,
        boolean canReadAll) {}
