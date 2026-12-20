package com.staffhub.auth.mapper;

import com.staffhub.auth.entity.PermissionRecord;
import com.staffhub.auth.entity.RoleRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 系統角色與功能權限碼資料存取介面（對應 {@code mapper/auth/RoleMapper.xml}）。
 *
 * <p>依專案 MyBatis 混合折衷派規範，本介面以 {@code roles} 主表為核心，並承載 {@code permissions} 字典與
 * {@code role_permissions} 多對多關聯表之維護查詢；所有 SQL 一律採 {@code #{param}} 參數綁定。
 */
@Mapper
public interface RoleMapper {

    /**
     * 依角色代碼查詢角色主鍵 ID（供應用層於交易內檢核父紀錄存在，遵循無物理外鍵護欄）。
     *
     * @param code 角色代碼（如 {@code ADMIN}、{@code HR}、{@code MANAGER}、{@code EMPLOYEE}）
     * @return 角色主鍵 ID，查無時回傳 {@link Optional#empty()}
     */
    Optional<Long> findIdByCode(@Param("code") String code);

    /**
     * 依角色主鍵 ID 查詢角色實體。
     *
     * @param id 角色主鍵 ID
     * @return 角色實體，查無時回傳 {@link Optional#empty()}
     */
    Optional<RoleRecord> findById(@Param("id") Long id);

    /**
     * 依角色代碼查詢並鎖定該角色列（{@code FOR UPDATE}），用於序列化涉及最後一位有效 {@code ADMIN} 之併發檢核。
     *
     * @param code 角色代碼
     * @return 鎖定後之角色實體
     */
    Optional<RoleRecord> findByCodeForUpdate(@Param("code") String code);

    /**
     * 查詢全系統所有角色定義（依主鍵升冪排序）。
     *
     * @return 角色清單
     */
    List<RoleRecord> findAllRoles();

    /**
     * 查詢全系統所有功能權限碼字典（依模組與代碼升冪排序）。
     *
     * @return 權限字典清單
     */
    List<PermissionRecord> findAllPermissions();

    /**
     * 查詢所有角色與權限碼的綁定配對（用於組裝角色權限矩陣，避免 N+1 查詢）。
     *
     * @return 角色與權限碼配對清單
     */
    List<RolePermissionCodePair> findAllRolePermissionPairs();

    /**
     * 依角色 ID 查詢該角色目前綁定的所有功能權限碼（依代碼升冪排序）。
     *
     * @param roleId 角色主鍵 ID
     * @return 功能權限碼清單
     */
    List<String> findPermissionCodesByRoleId(@Param("roleId") Long roleId);

    /**
     * 刪除指定角色的所有權限關聯紀錄（供整批取代前呼叫）。
     *
     * @param roleId 角色主鍵 ID
     * @return 受影響資料筆數
     */
    int deleteRolePermissionsByRoleId(@Param("roleId") Long roleId);

    /**
     * 寫入一筆角色與權限之邏輯關聯紀錄（呼叫前須確認角色與權限父紀錄皆存在）。
     *
     * @param roleId       角色主鍵 ID
     * @param permissionId 權限主鍵 ID
     * @param createdBy    操作者帳號 ID
     * @return 受影響資料筆數
     */
    int insertRolePermission(
            @Param("roleId") Long roleId,
            @Param("permissionId") Long permissionId,
            @Param("createdBy") Long createdBy);

    /**
     * 更新角色最後修改時間與修改者（於角色權限矩陣變更時同步留痕）。
     *
     * @param roleId    角色主鍵 ID
     * @param updatedBy 操作者帳號 ID
     * @return 受影響資料筆數
     */
    int touchRoleUpdatedAt(@Param("roleId") Long roleId, @Param("updatedBy") Long updatedBy);
}
