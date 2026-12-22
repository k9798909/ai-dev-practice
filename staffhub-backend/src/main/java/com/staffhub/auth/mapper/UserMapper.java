package com.staffhub.auth.mapper;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 系統登入帳號資料存取介面（對應 {@code mapper/auth/UserMapper.xml}）。
 *
 * <p>依專案 MyBatis 混合折衷派規範，本介面以 {@code users} 主表為核心，並承載其附屬多對多關聯表
 * {@code user_roles} 及登入授權所需之角色／權限碼查詢；所有 SQL 一律採 {@code #{param}} 參數綁定，
 * 且遵循 ADR-002 約束，絕不直接查詢或修改 {@code SPRING_SESSION} 相關資料表。
 */
@Mapper
public interface UserMapper {

    /**
     * 依登入帳號查詢使用者主檔。
     *
     * @param username 登入帳號名稱
     * @return 符合的使用者紀錄，查無時回傳 {@link Optional#empty()}
     */
    Optional<UserRecord> findByUsername(@Param("username") String username);

    /**
     * 依帳號主鍵 ID 查詢使用者主檔。
     *
     * @param id 帳號主鍵 ID
     * @return 符合的使用者紀錄，查無時回傳 {@link Optional#empty()}
     */
    Optional<UserRecord> findById(@Param("id") Long id);

    /**
     * 依帳號主鍵 ID 查詢帳號與關聯員工摘要（嚴格排除 {@code password_hash}）。
     *
     * @param id 帳號主鍵 ID
     * @return 帳號管理詳情基礎投影
     */
    Optional<AdminUserRow> findAdminUserById(@Param("id") Long id);

    /**
     * 依條件統計符合篩選的系統帳號總筆數（與 {@link #findAdminUserPage} 共用相同條件片段）。
     *
     * @param keyword  關鍵字（比對登入帳號、員工編號或姓名）
     * @param status   帳號狀態篩選
     * @param roleCode 角色代碼篩選
     * @return 總筆數
     */
    long countAdminUsers(
            @Param("keyword") String keyword,
            @Param("status") UserStatus status,
            @Param("roleCode") String roleCode);

    /**
     * 依條件分頁查詢系統帳號清單（依 {@code id ASC} 穩定排序，不含 {@code password_hash}）。
     *
     * @param keyword  關鍵字
     * @param status   帳號狀態篩選
     * @param roleCode 角色代碼篩選
     * @param limit    每頁筆數
     * @param offset   分頁偏移量
     * @return 帳號清單投影
     */
    List<AdminUserRow> findAdminUserPage(
            @Param("keyword") String keyword,
            @Param("status") UserStatus status,
            @Param("roleCode") String roleCode,
            @Param("limit") int limit,
            @Param("offset") int offset);

    /**
     * 批次查詢多個帳號所持有的角色代碼清單（避免分頁組裝 N+1 查詢）。
     *
     * @param userIds 帳號主鍵 ID 集合
     * @return 帳號與角色代碼配對清單
     */
    List<UserRoleCodePair> findRolePairsByUserIds(@Param("userIds") Collection<Long> userIds);

    /**
     * 依帳號 ID 查詢該帳號所擁有的全部角色代碼（依代碼升冪去重排序）。
     *
     * @param userId 帳號主鍵 ID
     * @return 角色代碼清單（若無角色則為空清單）
     */
    List<String> findRoleCodesByUserId(@Param("userId") Long userId);

    /**
     * 依帳號 ID 查詢該帳號透過角色所擁有的全部功能權限碼（依權限碼升冪去重排序）。
     *
     * @param userId 帳號主鍵 ID
     * @return 功能權限碼清單（若無權限則為空清單）
     */
    List<String> findPermissionCodesByUserId(@Param("userId") Long userId);

    /**
     * 統計目前狀態為 {@code ACTIVE} 且持有指定角色代碼的帳號數量（用於防最後一位有效 {@code ADMIN} 鎖死）。
     *
     * @param roleCode 角色代碼（例如 {@code ADMIN}）
     * @return 有效帳號筆數
     */
    long countActiveUsersByRoleCode(@Param("roleCode") String roleCode);

    /**
     * 查詢持有指定角色 ID 的所有登入帳號名稱（用於角色權限異動後即時踢除活躍 Session）。
     *
     * @param roleId 角色主鍵 ID
     * @return 登入帳號名稱清單
     */
    List<String> findUsernamesByRoleId(@Param("roleId") Long roleId);

    /**
     * 登入成功後更新最後登入時間，並清零連續失敗計數與暫時鎖定截止時間。
     *
     * @param id 帳號主鍵 ID
     * @return 受影響資料筆數
     */
    int updateLastLoginAt(@Param("id") Long id);

    /**
     * 原子性遞增連續登入失敗次數，達閾值時同時設定暫時鎖定截止時間（僅作用於 {@code ACTIVE} 且未暫時鎖定中之帳號）。
     *
     * @param username    已正規化之登入帳號名稱
     * @param maxAttempts 鎖定閾值
     * @param lockMinutes 鎖定分鐘數
     * @return 受影響資料筆數
     */
    int recordLoginFailure(
            @Param("username") String username,
            @Param("maxAttempts") int maxAttempts,
            @Param("lockMinutes") int lockMinutes);

    /**
     * 解除帳號的自動暫時鎖定並清零連續失敗計數。
     *
     * @param id        帳號主鍵 ID
     * @param updatedBy 操作管理員 ID
     * @return 受影響資料筆數
     */
    int unlockTemporaryLock(@Param("id") Long id, @Param("updatedBy") Long updatedBy);

    /**
     * 新增一筆系統登入帳號紀錄（成功後自動回填 {@code user.id}）。
     *
     * @param user 待新增之帳號實體（須設定 {@code username}、{@code passwordHash}、{@code status}）
     * @return 受影響資料筆數
     */
    int insertUser(UserRecord user);

    /**
     * 透過樂觀鎖更新帳號狀態（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param user 含 {@code id}、{@code status}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響資料筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updateStatusWithOptimisticLock(UserRecord user);

    /**
     * 透過樂觀鎖更新帳號密碼雜湊（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param user 含 {@code id}、{@code passwordHash}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響資料筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updatePasswordWithOptimisticLock(UserRecord user);

    /**
     * 本人修改密碼（透過樂觀鎖更新密碼雜湊、清除 {@code must_change_password} 與鎖定狀態，並更新 {@code password_changed_at}）。
     *
     * @param user 含 {@code id}、{@code passwordHash}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響資料筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int changeOwnPasswordWithOptimisticLock(UserRecord user);

    /**
     * 透過樂觀鎖遞增帳號版本號並記錄最後修改者（用於角色關聯整批取代時同步保護併發異動）。
     *
     * @param user 含 {@code id}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響資料筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int bumpVersionWithOptimisticLock(UserRecord user);

    /**
     * 刪除指定帳號的所有角色關聯（供角色整批取代前呼叫）。
     *
     * @param userId 帳號主鍵 ID
     * @return 受影響資料筆數
     */
    int deleteUserRolesByUserId(@Param("userId") Long userId);

    /**
     * 寫入一筆帳號與角色的邏輯關聯紀錄（呼叫前須於交易內透過 {@link RoleMapper} 確認角色父紀錄存在）。
     *
     * @param userId 帳號主鍵 ID
     * @param roleId 角色主鍵 ID
     * @return 受影響資料筆數
     */
    int insertUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);

    /**
     * 寫入一筆含操作者紀錄之帳號與角色邏輯關聯紀錄。
     *
     * @param userId    帳號主鍵 ID
     * @param roleId    角色主鍵 ID
     * @param createdBy 指派操作者帳號 ID
     * @return 受影響資料筆數
     */
    int insertUserRoleWithAudit(
            @Param("userId") Long userId, @Param("roleId") Long roleId, @Param("createdBy") Long createdBy);
}
