package com.staffhub.audit.service;

import com.staffhub.audit.dto.AuditFieldChange;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 稽核快照扁平鍵值差異比對工具（對應 Spec-007 與 V10 {@code audit_log_details} 明細展開）。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditDiffResolver {

    /**
     * 未提供 {@code @AuditField} 白名單時（如 {@link Map} 快照或舊版紀錄），忽略的技術稽核欄位。
     */
    private static final Set<String> IGNORED_DIFF_FIELDS = Set.of(
            "version", "createdAt", "updatedAt", "createdBy", "updatedBy");

    /**
     * 比對變更前後快照（使用預設回退字典解析欄位中文標籤）。
     *
     * @param beforeData 變更前快照物件（可為 {@code null}）
     * @param afterData  變更後快照物件（可為 {@code null}）
     * @return 差異欄位清單（無差異時回傳空清單）
     */
    public static List<AuditFieldChange> resolveChangedFields(Object beforeData, Object afterData) {
        return resolveChangedFields(beforeData, afterData, Map.of());
    }

    /**
     * 比對變更前後快照，並依白名單映射限制與解析欄位中文標籤。
     *
     * <p>當 {@code whitelistLabels} 非空時，僅輸出白名單內且值有變動的欄位（自動排除未標註之技術或敏感欄位）；
     * 當 {@code whitelistLabels} 為空時，比對全部非忽略欄位並以內建字典解析中文標籤。
     *
     * @param beforeData      變更前快照物件（可為 {@code null}）
     * @param afterData       變更後快照物件（可為 {@code null}）
     * @param whitelistLabels 經 {@link AuditFieldLabelResolver} 擷取之白名單欄位與中文標籤映射
     * @return 差異欄位清單（無差異時回傳空清單）
     */
    public static List<AuditFieldChange> resolveChangedFields(
            Object beforeData, Object afterData, Map<String, String> whitelistLabels) {
        Map<String, Object> beforeMap = toStringKeyMap(beforeData);
        Map<String, Object> afterMap = toStringKeyMap(afterData);

        boolean hasWhitelist = whitelistLabels != null && !whitelistLabels.isEmpty();
        Set<String> candidateKeys;
        if (hasWhitelist) {
            candidateKeys = new LinkedHashSet<>(whitelistLabels.keySet());
        } else {
            candidateKeys = new LinkedHashSet<>();
            candidateKeys.addAll(beforeMap.keySet());
            candidateKeys.addAll(afterMap.keySet());
        }

        List<AuditFieldChange> changes = new ArrayList<>();
        for (String key : candidateKeys) {
            if (!hasWhitelist && IGNORED_DIFF_FIELDS.contains(key)) {
                continue;
            }
            Object beforeVal = beforeMap.get(key);
            Object afterVal = afterMap.get(key);
            if (!Objects.equals(beforeVal, afterVal)) {
                String label = AuditFieldLabelResolver.resolveLabel(key, whitelistLabels);
                changes.add(new AuditFieldChange(key, label, beforeVal, afterVal));
            }
        }
        return changes;
    }

    private static Map<String, Object> toStringKeyMap(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(entry.getKey() == null ? "null" : String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }
}
