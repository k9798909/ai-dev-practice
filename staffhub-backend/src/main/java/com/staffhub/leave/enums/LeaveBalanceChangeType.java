package com.staffhub.leave.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 假別額度異動類型（對應 Spec-013 {@code leave_balance_logs.change_type}）。
 */
@Getter
@RequiredArgsConstructor
public enum LeaveBalanceChangeType {
    GRANT("開帳核給"),
    ADJUST("人資調整"),
    RESERVE("送單預佔"),
    COMMIT("核准實扣"),
    RELEASE("釋放預佔");

    private final String label;
}
