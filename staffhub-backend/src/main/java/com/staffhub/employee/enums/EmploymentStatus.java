package com.staffhub.employee.enums;

/**
 * 員工在職狀態列舉（對應 {@code employees.employment_status}）。
 */
public enum EmploymentStatus {

    /**
     * 在職中。
     */
    ACTIVE,

    /**
     * 留職停薪。
     */
    ON_LEAVE,

    /**
     * 已離職（取代物理刪除）。
     */
    RESIGNED
}
