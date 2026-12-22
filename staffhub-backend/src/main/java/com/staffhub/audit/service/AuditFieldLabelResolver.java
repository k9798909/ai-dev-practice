package com.staffhub.audit.service;

import com.staffhub.audit.annotation.AuditField;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 稽核欄位中文標籤解析器。
 *
 * <p>統一透過反射讀取快照物件上之 {@link AuditField} 白名單註解（並以 {@link ConcurrentHashMap} 快取），
 * 避免於 {@code audit} 模組硬編碼各業務模組之欄位中文對照表。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditFieldLabelResolver {

    private static final ConcurrentHashMap<Class<?>, Map<String, String>> ANNOTATION_CACHE =
            new ConcurrentHashMap<>();

    /**
     * 取得指定物件類別上所有標註 {@link AuditField} 之白名單欄位與中文名稱映射。
     *
     * <p>若傳入 {@code null}、{@link Map} 或未標註任何 {@link AuditField} 之類別，回傳空映射。
     */
    public static Map<String, String> extractAnnotatedFields(Object snapshot) {
        if (snapshot == null || snapshot instanceof Map<?, ?>) {
            return Map.of();
        }
        return ANNOTATION_CACHE.computeIfAbsent(snapshot.getClass(), AuditFieldLabelResolver::scanClass);
    }

    /**
     * 解析變更前後原始快照物件之白名單欄位與中文名稱聯集（保留宣告順序）。
     */
    public static Map<String, String> extractAnnotatedFields(Object beforeRaw, Object afterRaw) {
        Map<String, String> beforeFields = extractAnnotatedFields(beforeRaw);
        Map<String, String> afterFields = extractAnnotatedFields(afterRaw);
        if (beforeFields.isEmpty()) {
            return afterFields;
        }
        if (afterFields.isEmpty()) {
            return beforeFields;
        }
        Map<String, String> merged = new LinkedHashMap<>(beforeFields);
        merged.putAll(afterFields);
        return Collections.unmodifiableMap(merged);
    }

    /**
     * 依欄位英文鍵名解析中文顯示名稱：優先採用 {@link AuditField} 白名單映射，查無時回傳原鍵名。
     */
    public static String resolveLabel(String fieldName, Map<String, String> whitelistLabels) {
        if (fieldName == null) {
            return "";
        }
        String label = whitelistLabels != null ? whitelistLabels.get(fieldName) : null;
        if (label != null && !label.isBlank()) {
            return label;
        }
        return fieldName;
    }

    private static Map<String, String> scanClass(Class<?> type) {
        Map<String, String> result = new LinkedHashMap<>();
        if (type.isRecord()) {
            RecordComponent[] components = type.getRecordComponents();
            if (components != null) {
                for (RecordComponent component : components) {
                    AuditField annotation = component.getAnnotation(AuditField.class);
                    if (annotation != null && !annotation.value().isBlank()) {
                        result.put(component.getName(), annotation.value());
                    }
                }
            }
        } else {
            Class<?> current = type;
            while (current != null && current != Object.class) {
                for (Field field : current.getDeclaredFields()) {
                    AuditField annotation = field.getAnnotation(AuditField.class);
                    if (annotation != null && !annotation.value().isBlank()) {
                        result.putIfAbsent(field.getName(), annotation.value());
                    }
                }
                current = current.getSuperclass();
            }
        }
        return Collections.unmodifiableMap(result);
    }
}
