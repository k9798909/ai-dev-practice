package com.staffhub.department.dto;

import com.staffhub.department.enums.ManagerType;
import com.staffhub.employee.enums.EmploymentStatus;

import java.time.LocalDateTime;

/**
 * 組織單位主管指派紀錄回應 DTO。
 *
 * @param id               關聯紀錄主鍵 ID
 * @param departmentId     組織單位 ID
 * @param employeeId       員工主鍵 ID
 * @param employeeNo       員工編號
 * @param fullName         員工姓名
 * @param jobTitle         職稱顯示名稱
 * @param employmentStatus 員工在職狀態
 * @param managerType      主管性質（PRIMARY / DEPUTY）
 * @param createdAt        指派建立時間
 */
public record DepartmentManagerResponse(
        Long id,
        Long departmentId,
        Long employeeId,
        String employeeNo,
        String fullName,
        String jobTitle,
        EmploymentStatus employmentStatus,
        ManagerType managerType,
        LocalDateTime createdAt) {
}
