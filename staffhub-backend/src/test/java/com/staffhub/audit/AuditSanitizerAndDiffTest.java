package com.staffhub.audit;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.audit.dto.AuditFieldChange;
import com.staffhub.audit.service.AuditDataSanitizer;
import com.staffhub.audit.service.AuditDiffResolver;
import com.staffhub.audit.service.AuditFieldLabelResolver;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuditSanitizerAndDiffTest {

    private record SampleAnnotatedRecord(
            @AuditField("顯示名稱") String name,
            @AuditField("狀態") String status,
            String ignoredTechnicalField) {
    }

    @Test
    void shouldMaskSensitiveKeysRecursively() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("apiToken", "placeholder-token");
        nested.put("csrfHeader", "placeholder-csrf");
        nested.put("normalKey", "visible");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("username", "alice");
        payload.put("password", "placeholder-1");
        payload.put("passwordHash", "placeholder-2");
        payload.put("newPassword", "placeholder-3");
        payload.put("oldPassword", "placeholder-4");
        payload.put("sessionId", "placeholder-5");
        payload.put("session-id", "placeholder-6");
        payload.put("clientCookie", "placeholder-7");
        payload.put("secretKey", "placeholder-8");
        payload.put("nested", nested);
        payload.put("items", List.of(Map.of("refreshToken", "placeholder-9", "label", "ok")));

        Object result = AuditDataSanitizer.sanitize(payload);
        assertThat(result).isInstanceOf(Map.class);
        Map<?, ?> sanitized = (Map<?, ?>) result;

        assertThat(sanitized.get("username")).isEqualTo("alice");
        assertThat(sanitized.get("password")).isEqualTo("***");
        assertThat(sanitized.get("passwordHash")).isEqualTo("***");
        assertThat(sanitized.get("newPassword")).isEqualTo("***");
        assertThat(sanitized.get("oldPassword")).isEqualTo("***");
        assertThat(sanitized.get("sessionId")).isEqualTo("***");
        assertThat(sanitized.get("session-id")).isEqualTo("***");
        assertThat(sanitized.get("clientCookie")).isEqualTo("***");
        assertThat(sanitized.get("secretKey")).isEqualTo("***");

        Map<?, ?> sanitizedNested = (Map<?, ?>) sanitized.get("nested");
        assertThat(sanitizedNested.get("apiToken")).isEqualTo("***");
        assertThat(sanitizedNested.get("csrfHeader")).isEqualTo("***");
        assertThat(sanitizedNested.get("normalKey")).isEqualTo("visible");

        List<?> sanitizedItems = (List<?>) sanitized.get("items");
        Map<?, ?> firstItem = (Map<?, ?>) sanitizedItems.get(0);
        assertThat(firstItem.get("refreshToken")).isEqualTo("***");
        assertThat(firstItem.get("label")).isEqualTo("ok");
    }

    @Test
    void shouldResolveChangedFieldsAccurately() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("name", "舊部門");
        before.put("status", "ACTIVE");
        before.put("code", "DEPT-01");
        before.put("version", 1);
        before.put("updatedAt", "2026-12-21T10:00:00");

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("name", "新部門");
        after.put("status", "ACTIVE");
        after.put("code", "DEPT-01");
        after.put("note", "備註");
        after.put("version", 2);
        after.put("updatedAt", "2026-12-22T10:00:00");

        List<AuditFieldChange> changes = AuditDiffResolver.resolveChangedFields(before, after);

        assertThat(changes).containsExactly(
                new AuditFieldChange("name", "name", "舊部門", "新部門"),
                new AuditFieldChange("note", "note", null, "備註"));
    }

    @Test
    void shouldUseAuditFieldWhitelistAndChineseLabels() {
        SampleAnnotatedRecord before = new SampleAnnotatedRecord("舊名稱", "ACTIVE", "v1");
        SampleAnnotatedRecord after = new SampleAnnotatedRecord("新名稱", "ACTIVE", "v2");

        Map<String, String> whitelist = AuditFieldLabelResolver.extractAnnotatedFields(before, after);
        assertThat(whitelist)
                .containsEntry("name", "顯示名稱")
                .containsEntry("status", "狀態")
                .doesNotContainKey("ignoredTechnicalField");

        Map<String, Object> beforeMap = Map.of("name", "舊名稱", "status", "ACTIVE", "ignoredTechnicalField", "v1");
        Map<String, Object> afterMap = Map.of("name", "新名稱", "status", "ACTIVE", "ignoredTechnicalField", "v2");

        List<AuditFieldChange> changes = AuditDiffResolver.resolveChangedFields(beforeMap, afterMap, whitelist);
        assertThat(changes).containsExactly(new AuditFieldChange("name", "顯示名稱", "舊名稱", "新名稱"));
    }
}
