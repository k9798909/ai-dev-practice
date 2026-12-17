package com.staffhub.department.enums;

/**
 * 組織單位業務狀態列舉（對應 {@code departments.status}）。
 *
 * <p>全系統不對組織單位執行物理刪除，一律透過 {@link #ACTIVE} 與 {@link #INACTIVE} 管理啟用與停用生命週期。
 */
public enum DepartmentStatus {

    /**
     * 運作中。
     */
    ACTIVE,

    /**
     * 已停用／裁撤。
     */
    INACTIVE
}
