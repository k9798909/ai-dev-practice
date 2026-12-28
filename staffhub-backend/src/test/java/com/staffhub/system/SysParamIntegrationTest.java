package com.staffhub.system;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec-005 系統參數字典表與角色／權限 Metadata 同步整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-005 系統參數維護與 Metadata 同步整合測試")
class SysParamIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final String TEST_GROUP = "it_test_group";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM sys_params WHERE group_code = ?", TEST_GROUP);
    }

    private StaffHubUserPrincipal principalOf(Long id, String username, List<String> permissions) {
        return new StaffHubUserPrincipal(id, username, "N/A", UserStatus.ACTIVE, List.of(), permissions);
    }

    private JsonNode assertSuccess(MvcResult result) throws Exception {
        return ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
    }

    private JsonNode assertStatus(MvcResult result, ApiStatus status) throws Exception {
        return ApiEnvelopeAssertions.assertEnvelope(result, 200, status);
    }

    @Test
    @DisplayName("AC-1 & AC-2：Flyway V6 預置核心字典，已登入可取得角色與權限 Metadata")
    void metadataAndSeedShouldWork() throws Exception {
        // 未登入呼叫 /api/auth/metadata 回 401
        mockMvc.perform(get("/api/auth/metadata")).andExpect(status().isUnauthorized());

        // 一般已登入者可取得 5 角色與 12 權限碼（含 V8 之 audit:read、V11 之請假 3 碼與 V15 之 leave:manage）
        MvcResult result = mockMvc
                .perform(get("/api/auth/metadata").with(user(principalOf(100L, "employee", List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andReturn();
        JsonNode root = assertSuccess(result);
        assertEquals(5, root.path("data").path("roles").size());
        assertEquals(12, root.path("data").path("permissions").size());

        // V6 核心字典應包含 4 個系統群組
        Integer sysCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_params WHERE is_system = TRUE AND group_code IN ('user_status', 'employee_status', 'department_level', 'department_status')",
                Integer.class);
        assertEquals(11, sysCount);
    }

    @Test
    @DisplayName("AC-3：公開字典 API 僅回傳 enabled=true 且依 sort_order 排序，未登入回 401")
    void publicParamsEndpointShouldFilterEnabledAndRequireAuth() throws Exception {
        mockMvc.perform(get("/api/params").param("groups", "employee_status"))
                .andExpect(status().isUnauthorized());

        // 插入兩筆測試資料（一筆啟用、一筆停用）
        jdbcTemplate.update(
                "INSERT INTO sys_params (group_code, param_key, param_label, sort_order, enabled, is_system) VALUES (?, ?, ?, ?, ?, FALSE)",
                TEST_GROUP, "K_SECOND", "第二項", 20, true);
        jdbcTemplate.update(
                "INSERT INTO sys_params (group_code, param_key, param_label, sort_order, enabled, is_system) VALUES (?, ?, ?, ?, ?, FALSE)",
                TEST_GROUP, "K_FIRST", "第一項", 10, true);
        jdbcTemplate.update(
                "INSERT INTO sys_params (group_code, param_key, param_label, sort_order, enabled, is_system) VALUES (?, ?, ?, ?, ?, FALSE)",
                TEST_GROUP, "K_DISABLED", "已停用項", 5, false);

        MvcResult result = mockMvc
                .perform(get("/api/params")
                        .param("groups", TEST_GROUP + ",employee_status")
                        .with(user(principalOf(100L, "employee", List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andReturn();
        JsonNode root = assertSuccess(result);
        JsonNode items = root.path("data").path(TEST_GROUP);
        assertEquals(2, items.size());
        assertEquals("K_FIRST", items.get(0).path("key").asString());
        assertEquals("K_SECOND", items.get(1).path("key").asString());
        assertEquals(3, root.path("data").path("employee_status").size());
    }

    @Test
    @DisplayName("AC-4：IT_ADMIN 可完成自訂參數 CRUD，重複鍵與過期 version 回 03")
    void adminCrudAndOptimisticLockShouldWork() throws Exception {
        StaffHubUserPrincipal admin = principalOf(1L, "it-admin", List.of(PermissionCodes.SYSTEM_ADMIN));

        // 新增（刻意帶入 isSystem=true 確認後端強制覆蓋為 false）
        String createBody = JSON_MAPPER.writeValueAsString(Map.of(
                "groupCode", TEST_GROUP,
                "paramKey", "OPT_A",
                "paramLabel", "選項 A",
                "sortOrder", 10,
                "description", "初始說明",
                "isSystem", true));
        MvcResult createResult = mockMvc
                .perform(post("/api/admin/params")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andReturn();
        JsonNode created = assertSuccess(createResult).path("data");
        long id = created.path("id").asLong();
        assertFalse(created.path("isSystem").asBoolean());
        assertTrue(created.path("enabled").asBoolean());
        assertEquals(0, created.path("version").asInt());

        // 重複鍵回 03
        MvcResult dupResult = mockMvc
                .perform(post("/api/admin/params")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andReturn();
        assertStatus(dupResult, ApiStatus.BUSINESS_ERROR);

        // 編輯成功（version 0 -> 1）
        String updateBody = JSON_MAPPER.writeValueAsString(Map.of(
                "groupCode", TEST_GROUP,
                "paramKey", "OPT_A",
                "paramLabel", "選項 A（更新）",
                "sortOrder", 15,
                "description", "更新說明",
                "version", 0));
        MvcResult updateResult = mockMvc
                .perform(put("/api/admin/params/" + id)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andReturn();
        JsonNode updated = assertSuccess(updateResult).path("data");
        assertEquals("選項 A（更新）", updated.path("paramLabel").asString());
        assertEquals(1, updated.path("version").asInt());

        // 過期 version 回 03
        MvcResult staleResult = mockMvc
                .perform(put("/api/admin/params/" + id)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andReturn();
        assertStatus(staleResult, ApiStatus.BUSINESS_ERROR);

        // 停用（version 1 -> 2）
        String statusBody = JSON_MAPPER.writeValueAsString(Map.of("enabled", false, "version", 1));
        MvcResult statusResult = mockMvc
                .perform(patch("/api/admin/params/" + id + "/status")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody))
                .andReturn();
        JsonNode toggled = assertSuccess(statusResult).path("data");
        assertFalse(toggled.path("enabled").asBoolean());
        assertEquals(2, toggled.path("version").asInt());

        // 刪除
        MvcResult deleteResult = mockMvc
                .perform(delete("/api/admin/params/" + id).with(user(admin)).with(csrf()))
                .andReturn();
        assertSuccess(deleteResult);

        // 管理端 groups 端點正常回傳
        MvcResult groupsResult = mockMvc
                .perform(get("/api/admin/params/groups").with(user(admin)))
                .andReturn();
        JsonNode groupsNode = assertSuccess(groupsResult).path("data");
        assertTrue(groupsNode.size() >= 4);
    }

    @Test
    @DisplayName("AC-5：is_system=true 禁止改鍵值／停用／刪除，但允許修改顯示名稱與說明")
    void systemProtectedParamsShouldGuardKeyStatusAndDelete() throws Exception {
        StaffHubUserPrincipal admin = principalOf(1L, "it-admin", List.of(PermissionCodes.SYSTEM_ADMIN));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT id, param_label, sort_order, description, version FROM sys_params WHERE group_code = 'employee_status' AND param_key = 'ACTIVE'");
        long id = ((Number) row.get("id")).longValue();
        int origVersion = ((Number) row.get("version")).intValue();
        String origLabel = (String) row.get("param_label");
        int origSort = ((Number) row.get("sort_order")).intValue();
        String origDesc = (String) row.get("description");

        try {
            // 禁止改 param_key
            String badKeyBody = JSON_MAPPER.writeValueAsString(Map.of(
                    "groupCode", "employee_status",
                    "paramKey", "ACTIVE_RENAMED",
                    "paramLabel", origLabel,
                    "sortOrder", origSort,
                    "description", origDesc,
                    "version", origVersion));
            assertStatus(
                    mockMvc.perform(put("/api/admin/params/" + id)
                                    .with(user(admin))
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(badKeyBody))
                            .andReturn(),
                    ApiStatus.BUSINESS_ERROR);

            // 禁止停用
            String disableBody = JSON_MAPPER.writeValueAsString(Map.of("enabled", false, "version", origVersion));
            assertStatus(
                    mockMvc.perform(patch("/api/admin/params/" + id + "/status")
                                    .with(user(admin))
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(disableBody))
                            .andReturn(),
                    ApiStatus.BUSINESS_ERROR);

            // 禁止刪除
            assertStatus(
                    mockMvc.perform(delete("/api/admin/params/" + id).with(user(admin)).with(csrf()))
                            .andReturn(),
                    ApiStatus.BUSINESS_ERROR);

            // 允許修改 paramLabel 與 description
            String okBody = JSON_MAPPER.writeValueAsString(Map.of(
                    "groupCode", "employee_status",
                    "paramKey", "ACTIVE",
                    "paramLabel", "正式在職",
                    "sortOrder", origSort,
                    "description", "調整後說明",
                    "version", origVersion));
            JsonNode updated = assertSuccess(
                    mockMvc.perform(put("/api/admin/params/" + id)
                                    .with(user(admin))
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(okBody))
                            .andReturn()).path("data");
            assertEquals("正式在職", updated.path("paramLabel").asString());
        } finally {
            jdbcTemplate.update(
                    "UPDATE sys_params SET param_label = ?, sort_order = ?, description = ?, version = ? WHERE id = ?",
                    origLabel, origSort, origDesc, origVersion, id);
        }
    }

    @Test
    @DisplayName("AC-6：管理端未登入回 401，非 system:admin 回 403")
    void adminEndpointsShouldEnforce401And403() throws Exception {
        mockMvc.perform(get("/api/admin/params")).andExpect(status().isUnauthorized());

        StaffHubUserPrincipal hrManager = principalOf(
                2L,
                "hr-manager",
                List.of(PermissionCodes.EMPLOYEE_READ, PermissionCodes.EMPLOYEE_WRITE, PermissionCodes.DEPARTMENT_MANAGE));
        mockMvc.perform(get("/api/admin/params").with(user(hrManager))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/params/groups").with(user(hrManager))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/params")
                        .with(user(hrManager))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }
}
