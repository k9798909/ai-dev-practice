package com.staffhub.audit.dto;

/**
 * 稽核快照單一欄位變更明細。
 *
 * @param field  欄位英文鍵名
 * @param label  欄位中文顯示名稱（寫入時快照，或相容回退對照）
 * @param before 變更前值（已脫敏）
 * @param after  變更後值（已脫敏）
 */
public record AuditFieldChange(String field, String label, Object before, Object after) {
}
