package com.staffhub.audit.dto;

/**
 * 稽核快照單一欄位變更明細。
 *
 * @param field  欄位名稱
 * @param before 變更前值（已脫敏）
 * @param after  變更後值（已脫敏）
 */
public record AuditFieldChange(String field, Object before, Object after) {
}
