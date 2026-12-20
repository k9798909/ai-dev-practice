package com.staffhub.employee.entity;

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

    private String employeeNo;

    private Long userId;

    private Long departmentId;

    private String fullName;

    private String email;

    private String phone;

    private String jobTitle;

    private EmploymentStatus employmentStatus;

    private LocalDate hireDate;

    private LocalDate resignDate;

    private Long version;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private Long createdBy;

    private Long updatedBy;
}
