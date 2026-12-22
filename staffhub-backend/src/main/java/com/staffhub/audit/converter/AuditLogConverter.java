package com.staffhub.audit.converter;

import com.staffhub.audit.dto.AuditLogListItemResponse;
import com.staffhub.audit.entity.AuditLogRecord;
import org.mapstruct.Mapper;

/**
 * 稽核日誌領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper
public interface AuditLogConverter {

    /**
     * 將稽核日誌實體轉換為列表項目回應 DTO。
     *
     * @param record 稽核日誌實體
     * @return 列表項目回應 DTO
     */
    AuditLogListItemResponse toListItem(AuditLogRecord record);
}
