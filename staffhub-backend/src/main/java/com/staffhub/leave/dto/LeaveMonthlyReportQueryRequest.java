package com.staffhub.leave.dto;

import com.staffhub.leave.enums.LeaveReportAttendanceFilter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * HR 請假月報查詢條件（對應 Spec-012）。
 *
 * @param month        統計月份（{@code YYYY-MM}，選填，未帶時預設台北當月）
 * @param departmentId 部門篩選（選填，後端自動展開該部門與其子孫部門）
 * @param keyword      關鍵字（選填，比對工號或姓名）
 * @param attendance   出勤分類（{@code ALL} / {@code HAS_LEAVE} / {@code NO_LEAVE}）
 * @param page         頁碼（從 1 開始）
 * @param size         每頁筆數（1～100）
 */
public record LeaveMonthlyReportQueryRequest(
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "月份格式須為 YYYY-MM")
        String month,
        Long departmentId,
        @Size(max = 100, message = "關鍵字長度不可超過 100 字")
        String keyword,
        LeaveReportAttendanceFilter attendance,
        @Min(value = 1, message = "頁碼不可小於 1")
        Integer page,
        @Min(value = 1, message = "每頁筆數不可小於 1")
        @Max(value = 100, message = "每頁筆數不可超過 100")
        Integer size) {

    public int normalizedPage() {
        return page == null ? 1 : page;
    }

    public int normalizedSize() {
        return size == null ? 20 : size;
    }

    public LeaveReportAttendanceFilter normalizedAttendance() {
        return attendance == null ? LeaveReportAttendanceFilter.ALL : attendance;
    }
}
