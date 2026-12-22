package com.staffhub.system.converter;

import com.staffhub.system.dto.AdminMenuTreeNodeResponse;
import com.staffhub.system.entity.SysMenuRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 系統選單領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper
public interface MenuConverter {

    /**
     * 將選單資料列實體轉換為後台選單樹節點 DTO（子節點清單預設為空清單）。
     *
     * @param record 選單資料列實體
     * @return 後台選單樹節點 DTO
     */
    @Mapping(target = "sortOrder", defaultValue = "0")
    @Mapping(target = "children", expression = "java(java.util.List.of())")
    AdminMenuTreeNodeResponse toAdminNode(SysMenuRecord record);
}
