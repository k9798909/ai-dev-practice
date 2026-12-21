package com.staffhub.department;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.department.entity.Department;
import com.staffhub.department.mapper.DepartmentMapper;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Spec-003 組織部門樹 MockMvc 整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 *
 * <p>完整覆蓋 AC-1 ～ AC-5：正常三層建立／編輯／同層搬移與查詢組樹、稽核欄位（{@code created_by}／{@code updated_by}）與樂觀鎖遞增、
 * 業務規則拒絕（{@code "03"}）、欄位驗證失敗（{@code "02"}）、未登入 {@code 401}、越權 {@code 403} 與停用單位防資訊外洩。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-003 組織部門樹整合測試")
class DepartmentIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DepartmentMapper departmentMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdDepartmentIds = new ArrayList<>();

    @AfterEach
    void cleanUpDepartments() {
        for (Long id : createdDepartmentIds) {
            jdbcTemplate.update("DELETE FROM departments WHERE id = ?", id);
        }
        createdDepartmentIds.clear();
    }

    @Test
    @DisplayName("AC-1 & AC-2：具 department:manage 者可依序建立三層組織、編輯搬移並查得穩定排序之組織樹")
    void createUpdateMoveAndGetTree_succeedsWithAuditAndVersionIncrement() throws Exception {
        StaffHubUserPrincipal hrUser = hrPrincipal(101L);
        StaffHubUserPrincipal hrUser2 = hrPrincipal(202L);
        StaffHubUserPrincipal itAdmin = adminPrincipal(909L);
        String prefix = randomCodePrefix();

        // 1. 建立兩間公司（驗證多公司支援與 code 正規化：前後空白 + 小寫轉大寫）
        JsonNode companyB = createDepartment(hrUser, " " + prefix + "-b ", "分公司B", "COMPANY", null);
        JsonNode companyA = createDepartment(hrUser, prefix + "-a", "總公司A", "COMPANY", null);
        long companyAId = companyA.get("id").asLong();
        long companyBId = companyB.get("id").asLong();
        assertEquals((prefix + "-B"), companyB.get("code").asString());
        assertEquals(0L, companyA.get("version").asLong());

        // 驗證資料庫 created_by 與 updated_by 寫入操作者 users.id
        Department storedCompanyA = departmentMapper.findById(companyAId).orElseThrow();
        assertEquals(101L, storedCompanyA.getCreatedBy());
        assertEquals(101L, storedCompanyA.getUpdatedBy());

        // 2. 建立兩個處與一個組
        JsonNode rdDiv = createDepartment(hrUser, prefix + "-RD", "研發處", "DIVISION", companyAId);
        JsonNode hrDiv = createDepartment(hrUser, prefix + "-HR", "人資處", "DIVISION", companyAId);
        long rdDivId = rdDiv.get("id").asLong();
        long hrDivId = hrDiv.get("id").asLong();
        assertEquals("總公司A", rdDiv.get("parentName").asString());

        JsonNode beTeam = createDepartment(hrUser, prefix + "-BE", "後端組", "TEAM", rdDivId);
        long beTeamId = beTeam.get("id").asLong();
        assertEquals("研發處", beTeam.get("parentName").asString());

        // 3. 編輯組：修改名稱、代碼並同層搬移至人資處
        Map<String, Object> updateBody = new HashMap<>();
        updateBody.put("code", " " + prefix + "-hr-be ");
        updateBody.put("name", " 人資系統組 ");
        updateBody.put("parentId", hrDivId);
        updateBody.put("version", 0);

        // 驗證職責分離：IT_ADMIN 無 department:manage 權限不可修改部門（HTTP 403）
        MvcResult forbiddenUpdate = mockMvc.perform(put("/api/departments/{id}", beTeamId)
                        .with(user(itAdmin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(updateBody)))
                .andReturn();
        assertEquals(403, forbiddenUpdate.getResponse().getStatus());

        MvcResult updateResult = mockMvc.perform(put("/api/departments/{id}", beTeamId)
                        .with(user(hrUser2))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(updateBody)))
                .andReturn();
        JsonNode updateRoot = ApiEnvelopeAssertions.assertEnvelope(updateResult, 200, ApiStatus.SUCCESS);
        JsonNode updatedTeam = updateRoot.get("data");
        assertEquals(prefix + "-HR-BE", updatedTeam.get("code").asString());
        assertEquals("人資系統組", updatedTeam.get("name").asString());
        assertEquals(hrDivId, updatedTeam.get("parentId").asLong());
        assertEquals("人資處", updatedTeam.get("parentName").asString());
        assertEquals(1L, updatedTeam.get("version").asLong());

        // 驗證 updated_by 更新為 202L，created_by 維持 101L
        Department storedTeam = departmentMapper.findById(beTeamId).orElseThrow();
        assertEquals(101L, storedTeam.getCreatedBy());
        assertEquals(202L, storedTeam.getUpdatedBy());

        // 4. 查詢組織樹，驗證三層巢狀與 code ASC 排序
        MvcResult treeResult = mockMvc.perform(get("/api/departments/tree").with(user(employeePrincipal(303L))))
                .andReturn();
        JsonNode treeRoot = ApiEnvelopeAssertions.assertEnvelope(treeResult, 200, ApiStatus.SUCCESS);
        List<JsonNode> ourCompanies = findByCodePrefix(treeRoot.get("data"), prefix);
        assertEquals(2, ourCompanies.size());
        assertEquals(prefix + "-A", ourCompanies.get(0).get("code").asString());
        assertEquals(prefix + "-B", ourCompanies.get(1).get("code").asString());
        assertEquals(companyBId, ourCompanies.get(1).get("id").asLong());

        JsonNode aChildren = ourCompanies.get(0).get("children");
        assertEquals(2, aChildren.size());
        assertEquals(prefix + "-HR", aChildren.get(0).get("code").asString());
        assertEquals(prefix + "-RD", aChildren.get(1).get("code").asString());
        assertEquals(1, aChildren.get(0).get("children").size());
        assertEquals(prefix + "-HR-BE", aChildren.get(0).get("children").get(0).get("code").asString());
        assertEquals(0, aChildren.get(1).get("children").size());
    }

    @Test
    @DisplayName("AC-3：違反三層階層、代碼重複、啟停上下層規則與樂觀鎖衝突一律回 status=03")
    void businessRuleViolations_returnStatus03() throws Exception {
        StaffHubUserPrincipal hrUser = hrPrincipal(101L);
        String prefix = randomCodePrefix();

        JsonNode company = createDepartment(hrUser, prefix + "-HQ", "測試總部", "COMPANY", null);
        long companyId = company.get("id").asLong();
        JsonNode division = createDepartment(hrUser, prefix + "-DIV", "測試處", "DIVISION", companyId);
        long divisionId = division.get("id").asLong();
        JsonNode team = createDepartment(hrUser, prefix + "-TM", "測試組", "TEAM", divisionId);
        long teamId = team.get("id").asLong();

        // 1. 違反三層階層：TEAM 掛在 COMPANY 下
        assertPostBusinessError(hrUser, prefix + "-BAD1", "違法組", "TEAM", companyId);
        // 2. 違反三層階層：TEAM 下再建子單位
        assertPostBusinessError(hrUser, prefix + "-BAD2", "違法子組", "TEAM", teamId);
        // 3. 違反三層階層：COMPANY 帶 parentId
        assertPostBusinessError(hrUser, prefix + "-BAD3", "違法公司", "COMPANY", companyId);
        // 3b. 無物理外鍵護欄（ADR-004）：不存在之 parentId 新增與搬移皆回 "03"
        assertPostBusinessError(hrUser, prefix + "-BAD4", "孤兒處", "DIVISION", 999999L);
        Map<String, Object> badParentMove = new HashMap<>();
        badParentMove.put("code", prefix + "-DIV");
        badParentMove.put("name", "測試處");
        badParentMove.put("parentId", 999999L);
        badParentMove.put("version", 0);
        MvcResult badParentMoveResult = mockMvc.perform(put("/api/departments/{id}", divisionId)
                        .with(user(hrUser))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(badParentMove)))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(badParentMoveResult, 200, ApiStatus.BUSINESS_ERROR);
        // 4. 代碼重複（含小寫正規化後與既有重複）
        assertPostBusinessError(hrUser, " " + prefix.toLowerCase() + "-hq ", "重複代碼公司", "COMPANY", null);

        // 5. 停用仍有 ACTIVE 子單位之部門 → 回 "03"
        assertPatchStatus(hrUser, divisionId, "INACTIVE", 0L, ApiStatus.BUSINESS_ERROR);

        // 6. 正常依序停用：先停組、再停處
        JsonNode inactiveTeam = assertPatchStatus(hrUser, teamId, "INACTIVE", 0L, ApiStatus.SUCCESS);
        assertEquals("INACTIVE", inactiveTeam.get("status").asString());
        assertEquals(1L, inactiveTeam.get("version").asLong());

        // 重複停用 → 回 "03"
        assertPatchStatus(hrUser, teamId, "INACTIVE", 1L, ApiStatus.BUSINESS_ERROR);

        JsonNode inactiveDiv = assertPatchStatus(hrUser, divisionId, "INACTIVE", 0L, ApiStatus.SUCCESS);
        assertEquals("INACTIVE", inactiveDiv.get("status").asString());

        // 7. 上層為 INACTIVE 時單獨啟用下層單位 → 回 "03"
        assertPatchStatus(hrUser, teamId, "ACTIVE", 1L, ApiStatus.BUSINESS_ERROR);

        // 8. 於 INACTIVE 單位下新增子單位 → 回 "03"
        assertPostBusinessError(hrUser, prefix + "-NEW", "停用處下新組", "TEAM", divisionId);

        // 9. 樂觀鎖衝突（過期 version = 0）→ 編輯與啟停皆回 "03"
        Map<String, Object> staleUpdate = new HashMap<>();
        staleUpdate.put("code", prefix + "-DIV");
        staleUpdate.put("name", "過期版本更新");
        staleUpdate.put("parentId", companyId);
        staleUpdate.put("version", 0);
        MvcResult staleUpdateResult = mockMvc.perform(put("/api/departments/{id}", divisionId)
                        .with(user(hrUser))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(staleUpdate)))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(staleUpdateResult, 200, ApiStatus.BUSINESS_ERROR);

        assertPatchStatus(hrUser, divisionId, "ACTIVE", 0L, ApiStatus.BUSINESS_ERROR);

        // 10. 使用正確 version 先啟用上層處，再啟用下層組 → 皆成功
        assertPatchStatus(hrUser, divisionId, "ACTIVE", 1L, ApiStatus.SUCCESS);
        assertPatchStatus(hrUser, teamId, "ACTIVE", 1L, ApiStatus.SUCCESS);
    }

    @Test
    @DisplayName("AC-4：缺必填欄位、名稱超長或代碼含非法字元回 HTTP 200 + status=02 與 errors 明細")
    void invalidPayload_returnsStatus02WithFieldErrors() throws Exception {
        StaffHubUserPrincipal hrUser = hrPrincipal(101L);

        Map<String, Object> badPayload = new HashMap<>();
        badPayload.put("code", "bad@code!");
        badPayload.put("name", "A".repeat(101));
        badPayload.put("unitType", null);

        MvcResult result = mockMvc.perform(post("/api/departments")
                        .with(user(hrUser))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(badPayload)))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.VALIDATION_ERROR);
        List<String> errorFields = new ArrayList<>();
        for (JsonNode err : root.get("errors")) {
            errorFields.add(err.get("field").asString());
        }
        assertTrue(errorFields.contains("code"));
        assertTrue(errorFields.contains("name"));
        assertTrue(errorFields.contains("unitType"));
    }

    @Test
    @DisplayName("AC-5：未登入回 401、無 department:manage 寫入回 403，且查詢不洩漏已停用單位")
    void authenticationAuthorizationAndInactiveVisibility_enforcedStrictly() throws Exception {
        StaffHubUserPrincipal hrUser = hrPrincipal(101L);
        StaffHubUserPrincipal employee = employeePrincipal(303L);
        StaffHubUserPrincipal manager = managerPrincipal(404L);
        String prefix = randomCodePrefix();

        // 1. 未登入存取任一端點 → HTTP 401
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(get("/api/departments/tree")).andReturn(), 401, ApiStatus.UNAUTHORIZED);
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(get("/api/departments/1")).andReturn(), 401, ApiStatus.UNAUTHORIZED);
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/departments")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                        .andReturn(),
                401,
                ApiStatus.UNAUTHORIZED);

        // 建立一筆啟用公司並再建立一筆後停用，供權限與可見度測試
        JsonNode activeCompany = createDepartment(hrUser, prefix + "-ACT", "運作公司", "COMPANY", null);
        JsonNode inactiveCompany = createDepartment(hrUser, prefix + "-INA", "停用公司", "COMPANY", null);
        long activeId = activeCompany.get("id").asLong();
        long inactiveId = inactiveCompany.get("id").asLong();
        assertPatchStatus(hrUser, inactiveId, "INACTIVE", 0L, ApiStatus.SUCCESS);

        // 2. EMPLOYEE / MANAGER 呼叫寫入端點 → HTTP 403
        Map<String, Object> createPayload = Map.of(
                "code", prefix + "-FORB",
                "name", "無權建立",
                "unitType", "COMPANY");
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/departments")
                                .with(user(employee))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(createPayload)))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);

        Map<String, Object> updatePayload = new HashMap<>();
        updatePayload.put("code", prefix + "-ACT");
        updatePayload.put("name", "無權編輯");
        updatePayload.put("parentId", null);
        updatePayload.put("version", 0);
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(put("/api/departments/{id}", activeId)
                                .with(user(manager))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(updatePayload)))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);

        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(patch("/api/departments/{id}/status", activeId)
                                .with(user(employee))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"INACTIVE\",\"version\":0}"))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);

        // 3. 無 department:manage 者強制帶 includeInactive=true 仍僅回 ACTIVE 節點
        MvcResult empTreeResult = mockMvc.perform(
                        get("/api/departments/tree").param("includeInactive", "true").with(user(employee)))
                .andReturn();
        JsonNode empTreeRoot = ApiEnvelopeAssertions.assertEnvelope(empTreeResult, 200, ApiStatus.SUCCESS);
        List<JsonNode> empNodes = findByCodePrefix(empTreeRoot.get("data"), prefix);
        assertEquals(1, empNodes.size());
        assertEquals(prefix + "-ACT", empNodes.get(0).get("code").asString());

        // 具 department:manage 者帶 includeInactive=true 可同時看到 ACTIVE 與 INACTIVE
        MvcResult hrTreeResult = mockMvc.perform(
                        get("/api/departments/tree").param("includeInactive", "true").with(user(hrUser)))
                .andReturn();
        JsonNode hrTreeRoot = ApiEnvelopeAssertions.assertEnvelope(hrTreeResult, 200, ApiStatus.SUCCESS);
        List<JsonNode> hrNodes = findByCodePrefix(hrTreeRoot.get("data"), prefix);
        assertEquals(2, hrNodes.size());

        // 4. 無 department:manage 者查詢 INACTIVE 單筆 → 回 "01" 不洩漏存在性；查詢 ACTIVE 正常回 "00"
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(get("/api/departments/{id}", inactiveId).with(user(employee)))
                        .andReturn(),
                200,
                ApiStatus.NOT_FOUND);

        MvcResult empActiveDetail = mockMvc.perform(get("/api/departments/{id}", activeId).with(user(employee)))
                .andReturn();
        JsonNode empActiveRoot = ApiEnvelopeAssertions.assertEnvelope(empActiveDetail, 200, ApiStatus.SUCCESS);
        assertEquals(prefix + "-ACT", empActiveRoot.get("data").get("code").asString());
        assertNull(empActiveRoot.get("data").get("parentName").asString(null));

        // 具 department:manage 者查詢 INACTIVE 單筆 → 正常回 "00"
        MvcResult hrInactiveDetail = mockMvc.perform(get("/api/departments/{id}", inactiveId).with(user(hrUser)))
                .andReturn();
        JsonNode hrInactiveRoot = ApiEnvelopeAssertions.assertEnvelope(hrInactiveDetail, 200, ApiStatus.SUCCESS);
        assertEquals("INACTIVE", hrInactiveRoot.get("data").get("status").asString());
    }

    private JsonNode createDepartment(
            StaffHubUserPrincipal actor, String code, String name, String unitType, Long parentId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("code", code);
        body.put("name", name);
        body.put("unitType", unitType);
        body.put("parentId", parentId);

        MvcResult result = mockMvc.perform(post("/api/departments")
                        .with(user(actor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(body)))
                .andReturn();
        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        JsonNode data = root.get("data");
        createdDepartmentIds.add(data.get("id").asLong());
        return data;
    }

    private void assertPostBusinessError(
            StaffHubUserPrincipal actor, String code, String name, String unitType, Long parentId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("code", code);
        body.put("name", name);
        body.put("unitType", unitType);
        body.put("parentId", parentId);

        MvcResult result = mockMvc.perform(post("/api/departments")
                        .with(user(actor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(body)))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.BUSINESS_ERROR);
    }

    private JsonNode assertPatchStatus(
            StaffHubUserPrincipal actor, long id, String status, long version, ApiStatus expectedStatus)
            throws Exception {
        Map<String, Object> body = Map.of("status", status, "version", version);
        MvcResult result = mockMvc.perform(patch("/api/departments/{id}/status", id)
                        .with(user(actor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(body)))
                .andReturn();
        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, expectedStatus);
        return root.get("data");
    }

    private List<JsonNode> findByCodePrefix(JsonNode treeArray, String prefix) {
        List<JsonNode> matched = new ArrayList<>();
        for (JsonNode node : treeArray) {
            if (node.get("code").asString().startsWith(prefix)) {
                matched.add(node);
            }
        }
        return matched;
    }

    private String randomCodePrefix() {
        return "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 7).toUpperCase();
    }

    private StaffHubUserPrincipal hrPrincipal(Long userId) {
        return new StaffHubUserPrincipal(
                userId,
                "hr_test_" + userId,
                null,
                UserStatus.ACTIVE,
                List.of("HR_MANAGER"),
                List.of(
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.DEPARTMENT_MANAGE));
    }

    private StaffHubUserPrincipal adminPrincipal(Long userId) {
        return new StaffHubUserPrincipal(
                userId,
                "admin_test_" + userId,
                null,
                UserStatus.ACTIVE,
                List.of("IT_ADMIN"),
                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.SYSTEM_ADMIN));
    }

    private StaffHubUserPrincipal managerPrincipal(Long userId) {
        return new StaffHubUserPrincipal(
                userId,
                "mgr_test_" + userId,
                null,
                UserStatus.ACTIVE,
                List.of("MANAGER"),
                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.EMPLOYEE_DEPT));
    }

    private StaffHubUserPrincipal employeePrincipal(Long userId) {
        return new StaffHubUserPrincipal(
                userId,
                "emp_test_" + userId,
                null,
                UserStatus.ACTIVE,
                List.of("EMPLOYEE"),
                List.of(PermissionCodes.EMPLOYEE_SELF));
    }
}
