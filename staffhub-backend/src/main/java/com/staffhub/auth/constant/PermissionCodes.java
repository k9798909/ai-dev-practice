package com.staffhub.auth.constant;

/**
 * 集中管理 StaffHub 全系統的精簡功能權限碼常數（對應 {@code permissions.code}）。
 *
 * <p>後端 {@code @PreAuthorize} 與授權檢查一律引用本類別常數，嚴禁在業務程式碼中硬寫權限碼魔法字串或直接寫死角色名稱。
 */
public final class PermissionCodes {

    /**
     * 員工自助：查詢個人基本資料與在職狀態。
     */
    public static final String EMPLOYEE_SELF = "employee:self";

    /**
     * 主管檢視：查詢管轄組織子樹員工資料。
     */
    public static final String EMPLOYEE_DEPT = "employee:dept";

    /**
     * 員工管理：查詢全公司與新增／編輯員工主檔。
     */
    public static final String EMPLOYEE_MANAGE = "employee:manage";

    /**
     * 組織管理：維護公司→處→組階層結構與指派主管。
     */
    public static final String DEPARTMENT_MANAGE = "department:manage";

    /**
     * 系統管理：帳號啟停、角色與權限管理。
     */
    public static final String SYSTEM_ADMIN = "system:admin";

    private PermissionCodes() {
    }
}
