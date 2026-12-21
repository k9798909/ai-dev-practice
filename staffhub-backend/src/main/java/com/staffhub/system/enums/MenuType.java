package com.staffhub.system.enums;

/**
 * 動態選單節點類型（對應 {@code sys_menus.menu_type} 與 Spec-006）。
 */
public enum MenuType {
    /**
     * 目錄群組（{@code path} 必須為 {@code null}，僅供展開／收合使用）。
     */
    DIR,

    /**
     * 站內頁面連結（{@code path} 必填且須以 {@code /} 開頭）。
     */
    MENU
}
