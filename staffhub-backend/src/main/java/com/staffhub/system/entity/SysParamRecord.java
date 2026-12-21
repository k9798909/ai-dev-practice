package com.staffhub.system.entity;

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
    private String groupCode;
    private String paramKey;
    private String paramLabel;
    private Integer sortOrder;
    private Boolean enabled;
    private Boolean isSystem;
    private String description;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
