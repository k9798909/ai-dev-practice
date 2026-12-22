package com.staffhub.audit.enums;

/**
 * 操作稽核日誌動作代碼（對應 Spec-007）。
 */
public enum AuditAction {
    CREATE,
    UPDATE,
    STATUS_CHANGE,
    UPDATE_ROLES,
    UPDATE_PERMISSIONS,
    RESET_PASSWORD,
    CHANGE_PASSWORD,
    LOGIN_LOCKED,
    UNLOCK,
    ASSIGN_MANAGER,
    REMOVE_MANAGER,
    DELETE
}
