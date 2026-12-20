package com.staffhub.employee.dto;

import com.staffhub.employee.enums.EmploymentStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 員工清單分頁列表項目 DTO。
 *
 * @param id               員工主鍵 ID
 * @param employeeNo       員工編號
 * @param userId           綁定登入帳號 ID（未綁定為 null）
 * @param username         綁定登入帳號名稱（未綁定為 null）
 * @param departmentId     所屬組織單位 ID
 * @param departmentCode   所屬組織代碼
 * @param departmentName   所屬組織名稱
 * @param fullName         姓名
 * @param email            公司電子信箱
 * @param phone            聯絡電話或分機
 * @param jobTitle         職稱
 * @param employmentStatus 在職狀態
 * @param hireDate         到職日期
 * @param resignDate       離職日期
 * @param version          樂觀鎖版本號
 * @param updatedAt        最後更新時間
 */
public record EmployeeListItemResponse(
        Long id,
        String employeeNo,
        Long userId,
        String username,
        Long departmentId,
        String departmentCode,
        String departmentName,
        String fullName,
        String email,
        String phone,
        String jobTitle,
        EmploymentStatus employmentStatus,
        LocalDate hireDate,
        LocalDate resignDate,
        Long version,
        LocalDateTime updatedAt) {
}
