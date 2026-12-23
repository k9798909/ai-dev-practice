package com.staffhub.leave.enums;

/**
 * HR 請假月報出勤分類篩選條件（對應 Spec-012）。
 */
public enum LeaveReportAttendanceFilter {
    /** 全部人員 */
    ALL,
    /** 當月有已核准請假 */
    HAS_LEAVE,
    /** 當月無已核准請假 */
    NO_LEAVE
}
