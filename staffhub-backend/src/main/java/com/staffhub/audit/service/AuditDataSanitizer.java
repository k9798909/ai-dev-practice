package com.staffhub.audit.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 稽核快照集中式敏感欄位脫敏工具（對應 Spec-007）。
 *
 * <p>遞迴走訪 Map / List 結構，只要 Key（不分大小寫）命中敏感關鍵字，其值一律覆蓋為 {@code "***"}。
 * 所有業務模組的稽核快照皆統一經由此處脫敏，嚴禁各 Service 各自手寫脫敏邏輯。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditDataSanitizer {

    public static final String MASK = "***";

    /**
     * 敏感關鍵字清單（全部小寫，採子字串比對以涵蓋 {@code passwordHash}、{@code newPassword} 等變體）。
     */
    private static final List<String> SENSITIVE_KEYWORDS = List.of(
            "password",
            "token",
            "secret",
            "csrf",
            "sessionid",
            "cookie");

    /**
     * 遞迴脫敏任意由 JSON 轉換而成的 Map / List / 純量物件。
     *
     * @param value 待脫敏物件（可為 {@code null}）
     * @return 脫敏後的複本物件
     */
    public static Object sanitize(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = entry.getKey() == null ? "null" : String.valueOf(entry.getKey());
                if (isSensitiveKey(key)) {
                    sanitized.put(key, MASK);
                } else {
                    sanitized.put(key, sanitize(entry.getValue()));
                }
            }
            return sanitized;
        }
        if (value instanceof List<?> list) {
            List<Object> sanitized = new ArrayList<>(list.size());
            for (Object item : list) {
                sanitized.add(sanitize(item));
            }
            return sanitized;
        }
        return value;
    }

    /**
     * 判斷欄位名稱是否命中敏感關鍵字（不分大小寫，移除底線與連字號前／後皆可辨識）。
     *
     * @param key 欄位名稱
     * @return 敏感回傳 {@code true}，否則回傳 {@code false}
     */
    public static boolean isSensitiveKey(String key) {
        if (StringUtils.isBlank(key)) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        for (String keyword : SENSITIVE_KEYWORDS) {
            if (normalized.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
