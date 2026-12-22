package com.staffhub.leave.enums;

/**
 * 請假單簽核狀態列舉（對應 {@code leave_requests.status} 與 {@code sys_params.leave_status}）。
 */
public enum LeaveStatus {
    /** 待審核 */
    PENDING,
    /** 已核准（終態） */
    APPROVED,
    /** 已退回（終態） */
    REJECTED,
    /** 已撤回（終態） */
    CANCELLED
}
