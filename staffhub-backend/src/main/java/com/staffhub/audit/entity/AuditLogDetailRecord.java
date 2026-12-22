package com.staffhub.audit.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 對應 {@code audit_log_details} 資料表的持久化實體模型（嚴格 Append-only）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogDetailRecord {

    private Long id;
    private Long auditLogId;
    private String fieldName;
    private String fieldLabel;
    private String beforeValue;
    private String afterValue;
}
