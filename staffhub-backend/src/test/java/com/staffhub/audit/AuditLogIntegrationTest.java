package com.staffhub.audit;

import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import com.staffhub.infra.ApiEnvelopeAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec-007 操作稽核日誌與 OpenAPI 整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-007 操作稽核日誌與 OpenAPI 整合測試")
class AuditLogIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final String TEST_GROUP = "audit_it_group";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM sys_params WHERE group_code = ?", TEST_GROUP);
        jdbcTemplate.update(
                "DELETE FROM audit_log_details WHERE audit_log_id IN (SELECT id FROM audit_logs WHERE target_label LIKE ? OR target_id LIKE ?)",
                TEST_GROUP + "%",
                "rollback-test-%");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE target_label LIKE ?", TEST_GROUP + "%");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE target_id LIKE ?", "rollback-test-%");
    }

    private StaffHubUserPrincipal principalOf(Long id, String username, List<String> permissions) {
        return new StaffHubUserPrincipal(id, username, "N/A", UserStatus.ACTIVE, List.of(), permissions);
    }

    @Test
    @DisplayName("AC-5：未登入 401、無 audit:read 403、僅持 audit:read（無 system:admin）200、且 Append-only 無刪除端點")
    void auditEndpointsEnforceIndependentPermissionAndAppendOnly() throws Exception {
        MvcResult unauth = mockMvc.perform(get("/api/admin/audit-logs")).andReturn();
        ApiEnvelopeAssertions.assertEnvelope(unauth, 401, ApiStatus.UNAUTHORIZED);

        StaffHubUserPrincipal employee = principalOf(100L, "emp_user", List.of(PermissionCodes.EMPLOYEE_SELF));
        MvcResult forbidden = mockMvc.perform(get("/api/admin/audit-logs").with(user(employee)))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(forbidden, 403, ApiStatus.FORBIDDEN);

        // 驗證 audit:read 與 system:admin 完全解耦：僅有 audit:read 也能查詢稽核日誌
        StaffHubUserPrincipal auditor = principalOf(101L, "auditor_user", List.of(PermissionCodes.AUDIT_READ));
        MvcResult allowed = mockMvc.perform(get("/api/admin/audit-logs").with(user(auditor)))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(allowed, 200, ApiStatus.SUCCESS);

        // Append-only：不得存在刪除端點
        MvcResult deleteAttempt = mockMvc.perform(delete("/api/admin/audit-logs/1")
                        .with(user(auditor))
                        .with(csrf()))
                .andReturn();
        int deleteStatus = deleteAttempt.getResponse().getStatus();
        assertTrue(deleteStatus == 403 || deleteStatus == 404 || deleteStatus == 405,
                "Expected non-2xx for DELETE /api/admin/audit-logs/1 but got " + deleteStatus);
    }

    @Test
    @DisplayName("AC-2 & AC-4：新增與編輯系統參數會寫入 audit_logs、串聯 X-Trace-Id 並回傳 changedFields Diff")
    void sysParamWriteCreatesAuditLogWithMatchingTraceIdAndDiff() throws Exception {
        StaffHubUserPrincipal admin = principalOf(
                1L, "it_admin", List.of(PermissionCodes.SYSTEM_ADMIN, PermissionCodes.AUDIT_READ));

        String createTraceId = "trace-audit-create-0001";
        String createBody = JSON_MAPPER.writeValueAsString(Map.of(
                "groupCode", TEST_GROUP,
                "paramKey", "OPT_A",
                "paramLabel", "選項甲",
                "sortOrder", 1));

        MvcResult createResult = mockMvc.perform(post("/api/admin/params")
                        .with(user(admin))
                        .with(csrf())
                        .header(TraceIdContext.HEADER_NAME, createTraceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andReturn();
        JsonNode createdRoot = ApiEnvelopeAssertions.assertEnvelope(createResult, 200, ApiStatus.SUCCESS);
        JsonNode createdData = createdRoot.path("data");
        long paramId = createdData.path("id").asLong();
        int version = createdData.path("version").asInt();

        String updateTraceId = "trace-audit-update-0002";
        String updateBody = JSON_MAPPER.writeValueAsString(Map.of(
                "groupCode", TEST_GROUP,
                "paramKey", "OPT_A",
                "paramLabel", "選項甲已更新",
                "sortOrder", 2,
                "version", version));

        MvcResult updateResult = mockMvc.perform(put("/api/admin/params/" + paramId)
                        .with(user(admin))
                        .with(csrf())
                        .header(TraceIdContext.HEADER_NAME, updateTraceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(updateResult, 200, ApiStatus.SUCCESS);

        // 依 traceId + fieldName 查詢列表（驗證 audit_log_details 索引篩選與中文標籤）
        MvcResult listResult = mockMvc.perform(get("/api/admin/audit-logs")
                        .with(user(admin))
                        .param("traceId", updateTraceId)
                        .param("fieldName", "paramLabel"))
                .andReturn();
        JsonNode listRoot = ApiEnvelopeAssertions.assertEnvelope(listResult, 200, ApiStatus.SUCCESS);
        JsonNode listData = listRoot.path("data");
        assertEquals(1, listData.path("total").asInt());
        JsonNode item = listData.path("items").get(0);
        assertEquals(updateTraceId, item.path("traceId").asString());
        assertEquals("SYS_PARAM", item.path("module").asString());
        assertEquals("系統參數", item.path("moduleLabel").asString());
        assertEquals("UPDATE", item.path("action").asString());
        assertEquals("編輯", item.path("actionLabel").asString());
        long auditId = item.path("id").asLong();

        // 查詢不存在的異動欄位應回傳 0 筆
        MvcResult emptyByField = mockMvc.perform(get("/api/admin/audit-logs")
                        .with(user(admin))
                        .param("traceId", updateTraceId)
                        .param("fieldName", "nonExistentField"))
                .andReturn();
        JsonNode emptyData = ApiEnvelopeAssertions.assertEnvelope(emptyByField, 200, ApiStatus.SUCCESS)
                .path("data");
        assertEquals(0, emptyData.path("total").asInt());

        // 查詢詳情並驗證 audit_log_details 寫入與 changedFields 中文標籤快照
        Integer detailRowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log_details WHERE audit_log_id = ?", Integer.class, auditId);
        assertNotNull(detailRowCount);
        assertTrue(detailRowCount >= 2);

        MvcResult detailResult = mockMvc.perform(get("/api/admin/audit-logs/" + auditId).with(user(admin)))
                .andReturn();
        JsonNode detailRoot = ApiEnvelopeAssertions.assertEnvelope(detailResult, 200, ApiStatus.SUCCESS);
        JsonNode detailData = detailRoot.path("data");
        assertEquals("系統參數", detailData.path("moduleLabel").asString());
        assertEquals("編輯", detailData.path("actionLabel").asString());
        assertNotNull(detailData.path("beforeData"));
        assertNotNull(detailData.path("afterData"));
        assertTrue(detailData.path("changedFields").isArray());
        boolean hasParamLabelChange = false;
        for (JsonNode change : detailData.path("changedFields")) {
            if ("paramLabel".equals(change.path("field").asString())) {
                assertEquals("參數顯示名稱", change.path("label").asString());
                assertEquals("選項甲", change.path("before").asString());
                assertEquals("選項甲已更新", change.path("after").asString());
                hasParamLabelChange = true;
            }
        }
        assertTrue(hasParamLabelChange, "Expected paramLabel change with Chinese label snapshot");
    }

    @Test
    @DisplayName("AC-2：業務交易回滾時，Propagation.REQUIRED 稽核紀錄一併回滾不落庫")
    void auditLogRollsBackWithBusinessTransaction() {
        String targetId = "rollback-test-001";
        assertThrows(IllegalStateException.class, () -> transactionTemplate.executeWithoutResult(status -> {
            auditLogService.record(AuditLogCommand.builder()
                    .module(AuditModule.SYS_PARAM)
                    .action(AuditAction.CREATE)
                    .targetType("SYS_PARAM")
                    .targetId(targetId)
                    .targetLabel("rollback-label")
                    .afterData(Map.of("k", "v"))
                    .actorUserId(1L)
                    .build());
            throw new IllegalStateException("Simulated rollback");
        }));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE target_id = ?", Integer.class, targetId);
        assertEquals(0, count);
    }

    @Test
    @DisplayName("AC-6：test Profile 下可存取 /v3/api-docs 且包含稽核日誌端點")
    void openApiDocsAvailableInTestProfile() throws Exception {
        MvcResult docsResult = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        String json = docsResult.getResponse().getContentAsString();
        assertTrue(json.contains("/api/admin/audit-logs"));
    }
}
