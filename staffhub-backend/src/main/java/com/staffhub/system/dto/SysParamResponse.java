package com.staffhub.system.dto;

import com.staffhub.system.entity.SysParamRecord;

import java.time.LocalDateTime;

/**
 * 後台系統參數管理回傳 DTO（不包含內部 {@code createdBy}／{@code updatedBy} ID）。
 *
 * @param id          參數主鍵 ID
 * @param groupCode   參數群組代碼
 * @param paramKey    參數鍵值
 * @param paramLabel  繁體中文顯示名稱
 * @param sortOrder   排序值
 * @param enabled     是否啟用
 * @param isSystem    是否為系統核心保護參數
 * @param description 用途說明
 * @param version     樂觀鎖版本號
 * @param createdAt   建立時間
 * @param updatedAt   最後修改時間
 */
public record SysParamResponse(
        Long id,
        String groupCode,
        String paramKey,
        String paramLabel,
        int sortOrder,
        boolean enabled,
        boolean isSystem,
        String description,
        int version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /**
     * 將持久化實體轉換為安全對外 DTO。
     *
     * @param record 系統參數實體
     * @return 系統參數回應 DTO
     */
    public static SysParamResponse from(SysParamRecord record) {
        return new SysParamResponse(
                record.getId(),
                record.getGroupCode(),
                record.getParamKey(),
                record.getParamLabel(),
                record.getSortOrder() == null ? 0 : record.getSortOrder(),
                Boolean.TRUE.equals(record.getEnabled()),
                Boolean.TRUE.equals(record.getIsSystem()),
                record.getDescription(),
                record.getVersion() == null ? 0 : record.getVersion(),
                record.getCreatedAt(),
                record.getUpdatedAt());
    }
}
