package com.staffhub.system.entity;

import com.staffhub.audit.annotation.AuditField;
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

    @AuditField("上層節點 ID")
    private Long parentId;

    @AuditField("選單代碼")
    private String code;

    @AuditField("顯示名稱")
    private String title;

    @AuditField("節點類型")
    private String menuType;

    @AuditField("路由路徑")
    private String path;

    @AuditField("圖示鍵名")
    private String iconKey;

    @AuditField("所需權限碼")
    private String requiredAnyPermissions;

    @AuditField("排序")
    private Integer sortOrder;

    @AuditField("側邊欄顯示")
    private Boolean visible;

    @AuditField("是否啟用")
    private Boolean enabled;

    @AuditField("系統內建")
    private Boolean isSystem;

    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
