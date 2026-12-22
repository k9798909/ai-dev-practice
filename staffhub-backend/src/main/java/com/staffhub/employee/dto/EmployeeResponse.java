package com.staffhub.employee.dto;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.employee.enums.EmploymentStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 單一員工完整詳情 DTO（含所屬組織資訊、綁定帳號名稱與擔任主管之單位摘要）。
 *
 * @param id                 員工主鍵 ID
 * @param employeeNo         員工編號
 * @param userId             綁定登入帳號 ID（未綁定為 null）
 * @param username           綁定登入帳號名稱（未綁定為 null）
 * @param departmentId       所屬組織單位 ID
 * @param departmentCode     所屬組織代碼
 * @param departmentName     所屬組織名稱
 * @param fullName           姓名
 * @param email              公司電子信箱
 * @param phone              聯絡電話或分機
 * @param jobTitle           職稱
 * @param employmentStatus   在職狀態
 * @param hireDate           到職日期
 * @param resignDate         離職日期
 * @param version            樂觀鎖版本號
 * @param createdAt          建立時間
 * @param updatedAt          最後更新時間
 * @param managedDepartments 該員工擔任主管之組織單位清單
 */
public record EmployeeResponse(
        Long id,
        @AuditField("員工編號") String employeeNo,
        @AuditField("綁定帳號 ID") Long userId,
        @AuditField("登入帳號") String username,
        @AuditField("組織單位 ID") Long departmentId,
        @AuditField("組織代碼") String departmentCode,
        @AuditField("組織名稱") String departmentName,
        @AuditField("姓名") String fullName,
        @AuditField("電子信箱") String email,
        @AuditField("聯絡電話") String phone,
        @AuditField("職稱") String jobTitle,
        @AuditField("在職狀態") EmploymentStatus employmentStatus,
        @AuditField("到職日期") LocalDate hireDate,
        @AuditField("離職日期") LocalDate resignDate,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        @AuditField("主管部門清單") List<ManagedDepartmentSummary> managedDepartments) {
}
