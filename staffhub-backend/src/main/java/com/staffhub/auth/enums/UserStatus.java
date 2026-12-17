package com.staffhub.auth.enums;

/**
 * 系統登入帳號狀態列舉（對應資料表 {@code users.status}）。
 *
 * <p>以語意英文狀態取代物理刪除，並於登入與 {@code /api/auth/me} 檢查中嚴格把關帳號有效性。
 */
public enum UserStatus {
    /**
     * 帳號正常啟用，可登入與存取授權資源。
     */
    ACTIVE,
    /**
     * 帳號已停用（例如員工離職或人工停權），禁止登入並即時失效既有 Session。
     */
    DISABLED,
    /**
     * 帳號已鎖定，禁止登入並即時失效既有 Session。
     */
    LOCKED;

    /**
     * 判斷此帳號狀態是否為可正常登入與存取的啟用狀態。
     *
     * @return 若狀態為 {@link #ACTIVE} 則回傳 {@code true}，否則回傳 {@code false}
     */
    public boolean isActive() {
        return this == ACTIVE;
    }
}
