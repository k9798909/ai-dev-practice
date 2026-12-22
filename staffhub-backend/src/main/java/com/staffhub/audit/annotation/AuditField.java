package com.staffhub.audit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 標記可納入操作稽核日誌明細表（{@code audit_log_details}）之白名單欄位與中文顯示名稱。
 *
 * <p>僅有標註此註解的欄位或 Record 元件，在物件快照寫入時會被擷取展開為欄位變更明細；
 * 未標註之技術欄位（如 {@code version}、{@code createdAt}）或敏感欄位（如 {@code passwordHash}）一律自動排除。
 */
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditField {

    /**
     * 欄位之繁體中文顯示名稱（寫入時作為 {@code field_label} 快照保存）。
     */
    String value();
}
