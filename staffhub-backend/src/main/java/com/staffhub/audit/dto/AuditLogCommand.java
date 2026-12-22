package com.staffhub.audit.dto;

import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import lombok.Builder;

import java.util.Objects;

/**
 * 寫入操作稽核日誌之命令物件（取代長參數列表，避免相鄰 {@code String}／{@code Object} 填錯順序）。
 *
 * @param module      業務模組代碼（必填）
 * @param action      操作動作代碼（必填）
 * @param targetType  目標實體類型（必填）
 * @param targetId    目標實體識別碼（可為 {@code null}）
 * @param targetLabel 目標顯示名稱快照（可為 {@code null}）
 * @param beforeData  變更前快照物件（新增情境為 {@code null}）
 * @param afterData   變更後快照物件（刪除情境為 {@code null}）
 * @param actorUserId 呼叫端顯式指定之操作者帳號 ID（未指定時自動取目前登入者）
 */
@Builder
public record AuditLogCommand(
        AuditModule module,
        AuditAction action,
        String targetType,
        Object targetId,
        String targetLabel,
        Object beforeData,
        Object afterData,
        Long actorUserId) {

    public AuditLogCommand {
        Objects.requireNonNull(module, "稽核模組 module 不可為 null");
        Objects.requireNonNull(action, "稽核動作 action 不可為 null");
        Objects.requireNonNull(targetType, "稽核目標類型 targetType 不可為 null");
    }
}
