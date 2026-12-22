package com.staffhub.audit.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * {@code audit_logs} 資料表對應實體（Append-only）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogRecord {

    private Long id;
    private String traceId;
    private Long actorUserId;
    private String actorUsername;
    private String module;
    private String action;
    private String targetType;
    private String targetId;
    private String targetLabel;
    /** 已脫敏並序列化為 JSON 字串的變更前快照（寫入資料庫 JSONB 欄位） */
    private String beforeData;
    /** 已脫敏並序列化為 JSON 字串的變更後快照（寫入資料庫 JSONB 欄位） */
    private String afterData;
    private String ipAddress;
    private LocalDateTime createdAt;
}
