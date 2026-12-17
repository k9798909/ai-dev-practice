package com.staffhub.auth.mapper;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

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
     * 更新指定帳號的最後成功登入時間為資料庫當前系統時間（{@code Asia/Taipei}）。
     *
     * @param id 帳號主鍵 ID
     * @return 受影響資料筆數
     */
    int updateLastLoginAt(@Param("id") Long id);

    /**
     * 新增一筆系統登入帳號紀錄。
     *
     * @param username     登入帳號
     * @param passwordHash BCrypt 密碼雜湊值
     * @param status       初始帳號狀態
     * @return 受影響資料筆數
     */
    int insertUser(
            @Param("username") String username,
            @Param("passwordHash") String passwordHash,
            @Param("status") UserStatus status);

    /**
     * 寫入一筆帳號與角色的邏輯關聯紀錄（呼叫前須於交易內透過 {@link RoleMapper} 確認角色父紀錄存在）。
     *
     * @param userId 帳號主鍵 ID
     * @param roleId 角色主鍵 ID
     * @return 受影響資料筆數
     */
    int insertUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);
}
