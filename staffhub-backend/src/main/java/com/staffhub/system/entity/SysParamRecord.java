package com.staffhub.system.entity;

import com.staffhub.audit.annotation.AuditField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 對應 {@code sys_params} 資料表的持久化實體模型。
 *
 * <p>僅供後端 Service／Mapper 內部使用，禁止直接作為 Controller 對外回傳 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysParamRecord {

    private Long id;

    @AuditField("參數群組代碼")
    private String groupCode;

    @AuditField("參數鍵名")
    private String paramKey;

    @AuditField("參數顯示名稱")
    private String paramLabel;

    @AuditField("排序")
    private Integer sortOrder;

    @AuditField("是否啟用")
    private Boolean enabled;

    @AuditField("系統內建")
    private Boolean isSystem;

    @AuditField("說明")
    private String description;

    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
