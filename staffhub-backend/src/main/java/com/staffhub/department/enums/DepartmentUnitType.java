package com.staffhub.department.enums;

/**
 * 組織單位層級列舉（對應 {@code departments.unit_type}）。
 *
 * <p>StaffHub 採嚴格三層階層結構：{@link #COMPANY}（公司）→ {@link #DIVISION}（處）→ {@link #TEAM}（組），
 * 單位建立後不允許變更層級。
 */
public enum DepartmentUnitType {

    /**
     * 公司（最上層組織，{@code parent_id} 必須為 {@code null}）。
     */
    COMPANY,

    /**
     * 處（中層組織，{@code parent_id} 必須指向 {@link #COMPANY}）。
     */
    DIVISION,

    /**
     * 組（基層組織，{@code parent_id} 必須指向 {@link #DIVISION}，其下不可再建立子單位）。
     */
    TEAM
}
