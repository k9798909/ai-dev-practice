package com.staffhub.leave.enums;

/**
 * 請假時段列舉（最小單位 0.5 天，零時區問題）。
 */
public enum LeavePeriod {
    /** 全天（1.0 天） */
    FULL,
    /** 上午（0.5 天） */
    AM,
    /** 下午（0.5 天） */
    PM
}
