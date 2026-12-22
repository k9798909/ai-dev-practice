package com.staffhub.audit.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 操作稽核日誌所屬業務模組代碼（對應 Spec-007）。
 */
@Getter
@RequiredArgsConstructor
public enum AuditModule {
    AUTH("認證安全"),
    ADMIN_USER("帳號管理"),
    ADMIN_ROLE("角色權限"),
    DEPARTMENT("組織架構"),
    EMPLOYEE("員工主檔"),
    SYS_PARAM("系統參數"),
    MENU("選單管理"),
    LEAVE("請假管理");

    private final String label;

    /**
     * 依模組代碼取得對應中文顯示名稱；查無對應列舉時回傳原代碼。
     */
    public static String labelOf(String code) {
        if (code == null || code.isBlank()) {
            return code;
        }
        for (AuditModule module : values()) {
            if (module.name().equals(code)) {
                return module.label;
            }
        }
        return code;
    }
}
