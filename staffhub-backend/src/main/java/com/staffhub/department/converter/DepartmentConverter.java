package com.staffhub.department.converter;

import com.staffhub.department.dto.DepartmentResponse;
import com.staffhub.department.entity.Department;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 組織單位領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper
public interface DepartmentConverter {

    /**
     * 由組織單位實體與上層名稱組裝對外詳情 DTO。
     *
     * @param department 組織單位實體
     * @param parentName 上層組織單位名稱（無上層時為 {@code null}）
     * @return 對外回應 DTO
     */
    @Mapping(target = "parentName", source = "parentName")
    DepartmentResponse toResponse(Department department, String parentName);
}
