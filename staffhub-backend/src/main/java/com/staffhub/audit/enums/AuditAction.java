package com.staffhub.audit.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 操作稽核日誌動作代碼（對應 Spec-007）。
 */
@Getter
@RequiredArgsConstructor
public enum AuditAction {
    CREATE("新增"),
    UPDATE("編輯"),
    STATUS_CHANGE("狀態變更"),
    UPDATE_ROLES("指派角色"),
    UPDATE_PERMISSIONS("更新權限"),
    RESET_PASSWORD("重設密碼"),
    CHANGE_PASSWORD("本人改密"),
    LOGIN_LOCKED("登入鎖定"),
    UNLOCK("解除鎖定"),
    ASSIGN_MANAGER("指派主管"),
    REMOVE_MANAGER("解除主管"),
    APPROVE("核准"),
    REJECT("退回"),
    CANCEL("撤回"),
    EXPORT("匯出"),
    ADJUST("調整"),
    DELETE("刪除");

    private final String label;

    /**
     * 依動作代碼取得對應中文顯示名稱；查無對應列舉時回傳原代碼。
     */
    public static String labelOf(String code) {
        if (code == null || code.isBlank()) {
            return code;
        }
        for (AuditAction action : values()) {
            if (action.name().equals(code)) {
                return action.label;
            }
        }
        return code;
    }
}
