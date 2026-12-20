package com.staffhub.employee.dto;

import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.enums.ManagerType;

/**
 * 員工擔任主管之組織單位摘要 DTO。
 *
 * @param departmentId   組織單位主鍵 ID
 * @param departmentCode 組織代碼
 * @param departmentName 組織名稱
 * @param unitType       組織層級（COMPANY / DIVISION / TEAM）
 * @param managerType    主管性質（PRIMARY / DEPUTY）
 */
public record ManagedDepartmentSummary(
        Long departmentId,
        String departmentCode,
        String departmentName,
        DepartmentUnitType unitType,
        ManagerType managerType) {
}
