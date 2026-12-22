package com.staffhub.department.entity;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 對應 {@code departments} 資料表的持久化實體模型。
 *
 * <p>僅供後端組織服務與 Mapper 內部使用（支援 MyBatis 物件參數綁定與 {@code useGeneratedKeys} 主鍵回填），
 * 嚴禁直接作為 Controller 對外回傳 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Department {

    private Long id;

    @AuditField("組織代碼")
    private String code;

    @AuditField("組織名稱")
    private String name;

    @AuditField("組織層級")
    private DepartmentUnitType unitType;

    @AuditField("上層節點 ID")
    private Long parentId;

    @AuditField("狀態")
    private DepartmentStatus status;

    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
