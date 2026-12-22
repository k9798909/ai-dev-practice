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
 * 稽核快照扁平鍵值差異比對工具（對應 Spec-007）。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditDiffResolver {

    /**
     * 比對欄位差異時忽略的技術稽核欄位，避免版本號與時間戳每次更新都產生噪音 Diff。
     */
    private static final Set<String> IGNORED_DIFF_FIELDS = Set.of(
            "version", "createdAt", "updatedAt", "createdBy", "updatedBy");

    /**
     * 比對變更前後快照（預期為 {@link Map}），回傳值有變動的欄位清單。
     *
     * @param beforeData 變更前快照物件（可為 {@code null}）
     * @param afterData  變更後快照物件（可為 {@code null}）
     * @return 差異欄位清單（無差異時回傳空清單）
     */
    public static List<AuditFieldChange> resolveChangedFields(Object beforeData, Object afterData) {
        Map<String, Object> beforeMap = toStringKeyMap(beforeData);
        Map<String, Object> afterMap = toStringKeyMap(afterData);

        Set<String> allKeys = new LinkedHashSet<>();
        allKeys.addAll(beforeMap.keySet());
        allKeys.addAll(afterMap.keySet());

        List<AuditFieldChange> changes = new ArrayList<>();
        for (String key : allKeys) {
            if (IGNORED_DIFF_FIELDS.contains(key)) {
                continue;
            }
            Object beforeVal = beforeMap.get(key);
            Object afterVal = afterMap.get(key);
            if (!Objects.equals(beforeVal, afterVal)) {
                changes.add(new AuditFieldChange(key, beforeVal, afterVal));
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
