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
     * 員工查詢：檢視全公司員工主檔（唯讀）。
     */
    public static final String EMPLOYEE_READ = "employee:read";

    /**
     * 員工維護：新增／編輯全公司員工主檔與在職狀態變更（含離職／復職）。
     */
    public static final String EMPLOYEE_WRITE = "employee:write";

    /**
     * 組織查詢：檢視全公司組織架構（含已停用部門選項）。
     */
    public static final String DEPARTMENT_READ = "department:read";

    /**
     * 組織管理：維護公司→處→組階層結構與指派主管。
     */
    public static final String DEPARTMENT_MANAGE = "department:manage";

    /**
     * 系統管理：帳號啟停、角色與權限管理。
     */
    public static final String SYSTEM_ADMIN = "system:admin";

    /**
     * 稽核日誌查詢：檢視後台操作稽核紀錄與變更前後快照 Diff。
     */
    public static final String AUDIT_READ = "audit:read";

    /**
     * 請假自助：送出、查詢本人與撤回待審請假單。
     */
    public static final String LEAVE_SELF = "leave:self";

    /**
     * 請假簽核：查詢管轄組織子樹假單並核准或退回下屬請假單。
     */
    public static final String LEAVE_APPROVE = "leave:approve";

    /**
     * 請假查詢：人資唯讀查詢全公司請假單紀錄。
     */
    public static final String LEAVE_READ = "leave:read";

    /**
     * 假別額度維護：人資核給、調整與年度批次初始化員工假別額度。
     */
    public static final String LEAVE_MANAGE = "leave:manage";

    private PermissionCodes() {
    }
}
