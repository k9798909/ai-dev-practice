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
 * <p>優先透過反射讀取快照物件上之 {@link AuditField} 白名單註解（並以 {@link ConcurrentHashMap} 快取）；
 * 若為 {@link Map} 快照或 V10 上線前之歷史 JSONB 紀錄，則回退至內建常用欄位中文對照表。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditFieldLabelResolver {

    private static final ConcurrentHashMap<Class<?>, Map<String, String>> ANNOTATION_CACHE =
            new ConcurrentHashMap<>();

    /**
     * 供 {@link Map} 快照與歷史 JSONB 紀錄回退使用之欄位中文對照表。
     */
    private static final Map<String, String> FALLBACK_LABELS = Map.ofEntries(
            // 帳號與安全認證
            Map.entry("username", "登入帳號"),
            Map.entry("status", "狀態"),
            Map.entry("roles", "持有角色"),
            Map.entry("roleCode", "角色代碼"),
            Map.entry("permissions", "功能權限碼"),
            Map.entry("employee", "關聯員工"),
            Map.entry("lastLoginAt", "最後登入時間"),
            Map.entry("mustChangePassword", "必須修改密碼"),
            Map.entry("mustChangePasswordCleared", "已解除首次改密"),
            Map.entry("passwordChanged", "密碼已變更"),
            Map.entry("passwordReset", "密碼已重設"),
            Map.entry("sessionsRevoked", "已撤銷工作階段"),
            Map.entry("otherSessionsRevoked", "已撤銷其他裝置工作階段"),
            Map.entry("failedLoginCount", "連續登入失敗次數"),
            Map.entry("lockedUntil", "鎖定截止時間"),
            Map.entry("lockDurationMinutes", "鎖定分鐘數"),
            // 組織架構與主管指派
            Map.entry("code", "代碼"),
            Map.entry("name", "名稱"),
            Map.entry("unitType", "組織層級"),
            Map.entry("parentId", "上層節點 ID"),
            Map.entry("departmentId", "組織單位 ID"),
            Map.entry("departmentCode", "組織代碼"),
            Map.entry("departmentName", "組織名稱"),
            Map.entry("employeeId", "員工 ID"),
            Map.entry("managerType", "主管性質"),
            // 員工主檔
            Map.entry("employeeNo", "員工編號"),
            Map.entry("userId", "綁定帳號 ID"),
            Map.entry("fullName", "姓名"),
            Map.entry("email", "電子信箱"),
            Map.entry("phone", "聯絡電話"),
            Map.entry("jobTitle", "職稱"),
            Map.entry("employmentStatus", "在職狀態"),
            Map.entry("hireDate", "到職日期"),
            Map.entry("resignDate", "離職日期"),
            Map.entry("managedDepartments", "主管部門清單"),
            // 系統參數與選單
            Map.entry("groupCode", "參數群組代碼"),
            Map.entry("paramKey", "參數鍵名"),
            Map.entry("paramLabel", "參數顯示名稱"),
            Map.entry("sortOrder", "排序"),
            Map.entry("enabled", "是否啟用"),
            Map.entry("isSystem", "系統內建"),
            Map.entry("description", "說明"),
            Map.entry("title", "顯示名稱"),
            Map.entry("menuType", "節點類型"),
            Map.entry("path", "路由路徑"),
            Map.entry("iconKey", "圖示鍵名"),
            Map.entry("requiredAnyPermissions", "所需權限碼"),
            Map.entry("visible", "側邊欄顯示"));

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
     * 依欄位英文鍵名解析中文顯示名稱：優先採用白名單映射，其次採用內建回退字典，最終回傳原鍵名。
     */
    public static String resolveLabel(String fieldName, Map<String, String> whitelistLabels) {
        if (fieldName == null) {
            return "";
        }
        String label = whitelistLabels != null ? whitelistLabels.get(fieldName) : null;
        if (label != null && !label.isBlank()) {
            return label;
        }
        return FALLBACK_LABELS.getOrDefault(fieldName, fieldName);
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
