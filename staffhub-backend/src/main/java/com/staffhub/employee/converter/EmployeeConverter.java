package com.staffhub.employee.converter;

import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.dto.EmployeeResponse;
import com.staffhub.employee.dto.ManagedDepartmentSummary;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * 員工主檔領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper
public interface EmployeeConverter {

    /**
     * 由員工明細查詢結果與主管負責部門清單組裝員工詳情回應 DTO。
     *
     * @param detail             員工明細查詢列
     * @param managedDepartments 主管負責部門清單（為 {@code null} 時自動轉為空清單）
     * @return 員工詳情回應 DTO
     */
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(
            target = "managedDepartments",
            expression = "java(managedDepartments == null ? java.util.List.of() : managedDepartments)")
    EmployeeResponse toEmployeeResponse(
            EmployeeListItemResponse detail, List<ManagedDepartmentSummary> managedDepartments);
}
