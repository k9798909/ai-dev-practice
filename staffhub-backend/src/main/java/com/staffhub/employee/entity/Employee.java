package com.staffhub.employee.entity;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.employee.enums.EmploymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 員工主檔持久化實體（對應 {@code employees} 資料表）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Employee {

    private Long id;

    @AuditField("員工編號")
    private String employeeNo;

    @AuditField("綁定帳號 ID")
    private Long userId;

    @AuditField("組織單位 ID")
    private Long departmentId;

    @AuditField("姓名")
    private String fullName;

    @AuditField("電子信箱")
    private String email;

    @AuditField("聯絡電話")
    private String phone;

    @AuditField("職稱")
    private String jobTitle;

    @AuditField("在職狀態")
    private EmploymentStatus employmentStatus;

    @AuditField("到職日期")
    private LocalDate hireDate;

    @AuditField("離職日期")
    private LocalDate resignDate;

    private Long version;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private Long createdBy;

    private Long updatedBy;
}
