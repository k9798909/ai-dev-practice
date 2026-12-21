package com.staffhub.system.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 對應 {@code sys_menus} 資料表的持久化實體模型。
 *
 * <p>僅供後端 Service／Mapper 內部使用，禁止直接作為 Controller 對外回傳 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysMenuRecord {

    private Long id;
    private Long parentId;
    private String code;
    private String title;
    private String menuType;
    private String path;
    private String iconKey;
    private String requiredAnyPermissions;
    private Integer sortOrder;
    private Boolean visible;
    private Boolean enabled;
    private Boolean isSystem;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
