package com.staffhub.auth.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Optional;

/**
 * 系統角色資料存取介面（對應 {@code mapper/auth/RoleMapper.xml}）。
 *
 * <p>依專案 MyBatis 混合折衷派規範，本介面以 {@code roles} 主表為核心，並預留承載其附屬多對多關聯表
 * {@code role_permissions} 之擴充查詢；所有 SQL 一律採 {@code #{param}} 參數綁定。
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
}
