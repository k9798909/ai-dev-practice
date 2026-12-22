package com.staffhub.audit.mapper;

import com.staffhub.audit.entity.AuditLogDetailRecord;
import com.staffhub.audit.entity.AuditLogRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * {@code audit_logs} 與 {@code audit_log_details} 資料表 MyBatis Mapper（嚴格 Append-only：僅提供新增與查詢，禁止更新／刪除）。
 */
@Mapper
public interface AuditLogMapper {

    /**
     * 新增一筆稽核日誌主紀錄（{@code before_data} / {@code after_data} 於 SQL 端轉型為 JSONB）。
     *
     * @param record 稽核紀錄實體
     * @return 影響筆數
     */
    int insert(AuditLogRecord record);

    /**
     * 批次新增稽核日誌欄位變更明細（一欄一列）。
     *
     * @param details 明細紀錄清單
     * @return 影響筆數
     */
    int insertDetails(@Param("details") List<AuditLogDetailRecord> details);

    /**
     * 依稽核日誌主鍵查詢所有欄位變更明細（依 {@code id ASC} 保留原始宣告順序）。
     *
     * @param auditLogId 所屬稽核日誌 ID
     * @return 欄位變更明細清單
     */
    List<AuditLogDetailRecord> findDetailsByAuditLogId(@Param("auditLogId") Long auditLogId);

    /**
     * 依主鍵查詢單筆稽核紀錄（含 {@code before_data} / {@code after_data} 文字化 JSON）。
     *
     * @param id 稽核日誌主鍵 ID
     * @return 稽核紀錄實體
     */
    Optional<AuditLogRecord> findById(@Param("id") Long id);

    /**
     * 計算符合篩選條件的稽核紀錄總筆數。
     */
    long countByFilter(
            @Param("module") String module,
            @Param("action") String action,
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("actorUsername") String actorUsername,
            @Param("traceId") String traceId,
            @Param("fieldName") String fieldName,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /**
     * 分頁查詢符合條件的稽核紀錄摘要（不含 {@code before_data} / {@code after_data}，固定依 {@code created_at DESC, id DESC} 排序）。
     */
    List<AuditLogRecord> findPageByFilter(
            @Param("module") String module,
            @Param("action") String action,
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("actorUsername") String actorUsername,
            @Param("traceId") String traceId,
            @Param("fieldName") String fieldName,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("limit") int limit,
            @Param("offset") int offset);
}
