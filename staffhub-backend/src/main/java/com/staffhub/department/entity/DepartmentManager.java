package com.staffhub.department.entity;

import com.staffhub.department.enums.ManagerType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 組織單位多主管關聯持久化實體（對應 {@code department_managers} 資料表）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentManager {

    private Long id;

    private Long departmentId;

    private Long employeeId;

    private ManagerType managerType;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private Long createdBy;

    private Long updatedBy;
}
