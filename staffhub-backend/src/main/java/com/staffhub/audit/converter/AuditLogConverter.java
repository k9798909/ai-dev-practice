package com.staffhub.audit.converter;

import com.staffhub.audit.dto.AuditLogListItemResponse;
import com.staffhub.audit.entity.AuditLogRecord;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 稽核日誌領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper(imports = {AuditModule.class, AuditAction.class})
public interface AuditLogConverter {

    /**
     * 將稽核日誌實體轉換為列表項目回應 DTO（含模組與動作中文顯示名稱）。
     *
     * @param record 稽核日誌實體
     * @return 列表項目回應 DTO
     */
    @Mapping(target = "moduleLabel", expression = "java(AuditModule.labelOf(record.getModule()))")
    @Mapping(target = "actionLabel", expression = "java(AuditAction.labelOf(record.getAction()))")
    AuditLogListItemResponse toListItem(AuditLogRecord record);
}
