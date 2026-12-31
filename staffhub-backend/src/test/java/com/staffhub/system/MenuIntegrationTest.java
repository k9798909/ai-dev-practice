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

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * Spec-006 動態選單樹（MenuTree，權限碼驅動）整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-006 動態選單樹整合測試")
class MenuIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final String TEST_PREFIX = "it-menu-";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanup() {
        // 先刪子節點再刪父節點，避免測試殘留
        jdbcTemplate.update("DELETE FROM sys_menus WHERE code LIKE ? AND parent_id IS NOT NULL", TEST_PREFIX + "%");
        jdbcTemplate.update("DELETE FROM sys_menus WHERE code LIKE ?", TEST_PREFIX + "%");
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

    private List<String> extractCodes(JsonNode arrayNode) {
        List<String> codes = new ArrayList<>();
        for (JsonNode node : arrayNode) {
            codes.add(node.path("code").asString());
        }
        return codes;
    }

    private JsonNode findNodeByCode(JsonNode arrayNode, String targetCode) {
        for (JsonNode node : arrayNode) {
            if (targetCode.equals(node.path("code").asString())) {
                return node;
            }
            JsonNode nested = findNodeByCode(node.path("children"), targetCode);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    @Test
    @DisplayName("AC-1 & AC-2：Flyway V7 預置 10 筆選單，不同角色依權限碼過濾並自動裁剪空目錄")
    void seedAndRoleFilteringShouldMatchSpec() throws Exception {
        Integer totalSeed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menus WHERE code IN ('home','departments','hr-group','employees','profile','system-group','admin-users','admin-roles','admin-params','admin-menus')",
                Integer.class);
        assertEquals(10, totalSeed);

        // EMPLOYEE：可見 home, departments, hr-group -> profile, notifications；不可見 employees 與 system-group
        MvcResult empRes = mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(10L, "employee", List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andReturn();
        JsonNode empData = assertSuccess(empRes).path("data");
        assertEquals(List.of("home", "departments", "hr-group", "notifications"), extractCodes(empData));
        assertEquals(List.of("profile"), extractCodes(empData.get(2).path("children")));

        // HR_MANAGER / MANAGER：可見 employees 與 profile, notifications；不可見 system-group
        MvcResult hrRes = mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(20L, "hr-manager",
                                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.EMPLOYEE_READ)))))
                .andReturn();
        JsonNode hrData = assertSuccess(hrRes).path("data");
        assertEquals(List.of("home", "departments", "hr-group", "notifications"), extractCodes(hrData));
        assertEquals(List.of("employees", "profile"), extractCodes(hrData.get(2).path("children")));

        // IT_ADMIN：可見 system-group 下 4 筆管理頁與 notifications；不可見 employees（職責分離）
        MvcResult adminRes = mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(30L, "it-admin",
                                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.SYSTEM_ADMIN)))))
                .andReturn();
        JsonNode adminData = assertSuccess(adminRes).path("data");
        assertEquals(List.of("home", "departments", "hr-group", "system-group", "notifications"), extractCodes(adminData));
        assertEquals(List.of("profile"), extractCodes(adminData.get(2).path("children")));
        assertEquals(
                List.of("admin-users", "admin-roles", "admin-params", "admin-menus"),
                extractCodes(adminData.get(3).path("children")));
    }

    @Test
    @DisplayName("V17 選單樹重構：表單中心（自助＋簽核）與人事管理（HR 查詢／額度／月報）分層正確")
    void refactoredMenuTreeShouldSeparateFormsCenterAndHrManagement() throws Exception {
        Integer oldGroupCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menus WHERE code = 'leave-group'", Integer.class);
        assertEquals(0, oldGroupCount);

        // 一般員工（含 leave:self）：表單中心見我的請假單與我的額度；人事管理見個人資料
        JsonNode empData = assertSuccess(mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(11L, "emp-leave",
                                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.LEAVE_SELF)))))
                .andReturn()).path("data");
        assertEquals(List.of("home", "departments", "forms-group", "hr-group", "notifications"), extractCodes(empData));
        assertEquals(List.of("my-leaves", "my-leave-balances"), extractCodes(empData.get(2).path("children")));
        assertEquals(List.of("profile"), extractCodes(empData.get(3).path("children")));

        // 主管（含 leave:self + leave:approve + employee:dept）：表單中心多出請假簽核；人事管理見員工管理與個人資料
        JsonNode mgrData = assertSuccess(mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(12L, "mgr-leave",
                                List.of(
                                        PermissionCodes.EMPLOYEE_SELF,
                                        PermissionCodes.EMPLOYEE_DEPT,
                                        PermissionCodes.LEAVE_SELF,
                                        PermissionCodes.LEAVE_APPROVE)))))
                .andReturn()).path("data");
        assertEquals(List.of("home", "departments", "forms-group", "hr-group", "notifications"), extractCodes(mgrData));
        assertEquals(
                List.of("my-leaves", "my-leave-balances", "leave-approvals"),
                extractCodes(mgrData.get(2).path("children")));
        assertEquals(List.of("employees", "profile"), extractCodes(mgrData.get(3).path("children")));

        // HR（含 employee:read + leave:self + leave:read + leave:manage）：HR 請假查詢／額度／月報皆歸入人事管理
        JsonNode hrData = assertSuccess(mockMvc
                .perform(get("/api/auth/menus")
                        .with(user(principalOf(13L, "hr-leave",
                                List.of(
                                        PermissionCodes.EMPLOYEE_SELF,
                                        PermissionCodes.EMPLOYEE_READ,
                                        PermissionCodes.LEAVE_SELF,
                                        PermissionCodes.LEAVE_READ,
                                        PermissionCodes.LEAVE_MANAGE)))))
                .andReturn()).path("data");
        assertEquals(List.of("home", "departments", "forms-group", "hr-group", "notifications"), extractCodes(hrData));
        assertEquals(List.of("my-leaves", "my-leave-balances"), extractCodes(hrData.get(2).path("children")));
        assertEquals(
                List.of("employees", "profile", "hr-leaves", "hr-leave-balances", "hr-leave-monthly-report"),
                extractCodes(hrData.get(3).path("children")));
    }

    @Test
    @DisplayName("AC-4：未登入呼叫選單 API 回 401；非 system:admin 呼叫管理端回 403")
    void endpointsShouldEnforceAuthenticationAndAuthorization() throws Exception {
        mockMvc.perform(get("/api/auth/menus")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/menus")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/menus")
                        .with(user(principalOf(10L, "employee", List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC-3：IT_ADMIN 可完整 CRUD 自訂選單樹，且防環、刪前子節點、無效權限碼與樂觀鎖皆生效")
    void adminMenuCrudAndGuardsShouldWork() throws Exception {
        StaffHubUserPrincipal admin = principalOf(1L, "it-admin", List.of(PermissionCodes.SYSTEM_ADMIN));

        // 1. 新增父目錄 DIR
        Map<String, Object> createDir = Map.of(
                "code", TEST_PREFIX + "dir-a",
                "title", "測試目錄A",
                "menuType", "DIR",
                "iconKey", "Setting",
                "sortOrder", 90);
        MvcResult dirRes = mockMvc.perform(post("/api/admin/menus")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(createDir)))
                .andReturn();
        JsonNode dirNode = assertSuccess(dirRes).path("data");
        long dirAId = dirNode.path("id").asLong();
        int dirAVersion = dirNode.path("version").asInt();

        // 2. 新增子目錄 DIR-B
        Map<String, Object> createDirB = Map.of(
                "parentId", dirAId,
                "code", TEST_PREFIX + "dir-b",
                "title", "測試子目錄B",
                "menuType", "DIR",
                "sortOrder", 10);
        JsonNode dirBNode = assertSuccess(mockMvc.perform(post("/api/admin/menus")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(createDirB)))
                .andReturn()).path("data");
        long dirBId = dirBNode.path("id").asLong();

        // 3. 防環檢查：不可將 dirA 的 parentId 設為自身子目錄 dirB
        Map<String, Object> cycleUpdate = new LinkedHashMap<>();
        cycleUpdate.put("parentId", dirBId);
        cycleUpdate.put("code", TEST_PREFIX + "dir-a");
        cycleUpdate.put("title", "測試目錄A");
        cycleUpdate.put("menuType", "DIR");
        cycleUpdate.put("sortOrder", 90);
        cycleUpdate.put("visible", true);
        cycleUpdate.put("enabled", true);
        cycleUpdate.put("version", dirAVersion);
        assertStatus(mockMvc.perform(put("/api/admin/menus/{id}", dirAId)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(cycleUpdate)))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 4. 尚有子節點時禁止刪除 dirA
        assertStatus(mockMvc.perform(delete("/api/admin/menus/{id}", dirAId)
                        .with(user(admin))
                        .with(csrf()))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 5. 無效權限碼應拒絕
        Map<String, Object> badPerm = Map.of(
                "parentId", dirBId,
                "code", TEST_PREFIX + "bad-perm",
                "title", "無效權限頁",
                "menuType", "MENU",
                "path", "/bad-perm",
                "requiredAnyPermissions", "no:such:perm");
        assertStatus(mockMvc.perform(post("/api/admin/menus")
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(badPerm)))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 6. 樂觀鎖 version 更新：成功一次後再用舊版號應被拒絕
        JsonNode patched = assertSuccess(mockMvc.perform(patch("/api/admin/menus/{id}/status", dirBId)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("enabled", false, "version", 0))))
                .andReturn()).path("data");
        assertFalse(patched.path("enabled").asBoolean());
        assertEquals(1, patched.path("version").asInt());

        assertStatus(mockMvc.perform(patch("/api/admin/menus/{id}/status", dirBId)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("enabled", true, "version", 0))))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 7. 依序刪除子節點與父節點應成功
        assertSuccess(mockMvc.perform(delete("/api/admin/menus/{id}", dirBId).with(user(admin)).with(csrf())).andReturn());
        assertSuccess(mockMvc.perform(delete("/api/admin/menus/{id}", dirAId).with(user(admin)).with(csrf())).andReturn());
    }

    @Test
    @DisplayName("AC-5：is_system 核心選單禁止刪除，且 admin-menus 禁止停用或隱藏")
    void systemMenusShouldBeProtectedFromLockout() throws Exception {
        StaffHubUserPrincipal admin = principalOf(1L, "it-admin", List.of(PermissionCodes.SYSTEM_ADMIN));

        JsonNode tree = assertSuccess(mockMvc.perform(get("/api/admin/menus").with(user(admin))).andReturn()).path("data");
        JsonNode adminMenusNode = findNodeByCode(tree, "admin-menus");
        assertTrue(adminMenusNode != null && adminMenusNode.path("isSystem").asBoolean());
        long adminMenusId = adminMenusNode.path("id").asLong();
        int version = adminMenusNode.path("version").asInt();

        // 禁止刪除
        assertStatus(mockMvc.perform(delete("/api/admin/menus/{id}", adminMenusId)
                        .with(user(admin))
                        .with(csrf()))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 禁止停用
        assertStatus(mockMvc.perform(patch("/api/admin/menus/{id}/status", adminMenusId)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("enabled", false, "version", version))))
                .andReturn(), ApiStatus.BUSINESS_ERROR);

        // 禁止隱藏
        assertStatus(mockMvc.perform(patch("/api/admin/menus/{id}/status", adminMenusId)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("visible", false, "version", version))))
                .andReturn(), ApiStatus.BUSINESS_ERROR);
    }
}
