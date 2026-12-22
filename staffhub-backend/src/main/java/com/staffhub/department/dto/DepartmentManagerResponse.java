package com.staffhub.department.dto;

import com.staffhub.audit.annotation.AuditField;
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
        @AuditField("組織單位 ID") Long departmentId,
        @AuditField("員工 ID") Long employeeId,
        @AuditField("員工編號") String employeeNo,
        @AuditField("姓名") String fullName,
        @AuditField("職稱") String jobTitle,
        @AuditField("在職狀態") EmploymentStatus employmentStatus,
        @AuditField("主管性質") ManagerType managerType,
        LocalDateTime createdAt) {
}
