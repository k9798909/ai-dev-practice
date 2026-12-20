package com.staffhub.auth.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 對應 {@code permissions} 資料表的持久化實體模型。
 *
 * <p>僅供後端 RBAC 權限字典查詢與驗證使用，禁止直接作為 Controller 對外回傳 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PermissionRecord {

    private Long id;
    private String code;
    private String name;
    private String module;
}
