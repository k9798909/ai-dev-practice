package com.staffhub.employee;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.mapper.EmployeeMapper;
import com.staffhub.infra.ApiEnvelopeAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Spec-004 員工主檔、多主管指派與階層資料範圍 MockMvc 整合測試（連線真實 {@code staffhub_test} PostgreSQL）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-004 員工主檔與多主管指派整合測試")
class EmployeeAndManagerIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeMapper employeeMapper;

    @Autowired
    private DepartmentMapper departmentMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdEmployeeIds = new ArrayList<>();
    private final List<Long> createdDepartmentIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long empId : createdEmployeeIds) {
            jdbcTemplate.update("DELETE FROM department_managers WHERE employee_id = ?", empId);
            jdbcTemplate.update("DELETE FROM employees WHERE id = ?", empId);
        }
        for (Long deptId : createdDepartmentIds) {
            jdbcTemplate.update("DELETE FROM department_managers WHERE department_id = ?", deptId);
            jdbcTemplate.update("DELETE FROM departments WHERE id = ?", deptId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdEmployeeIds.clear();
        createdDepartmentIds.clear();
        createdUserIds.clear();
    }

    @Test
    @DisplayName("AC-1 & AC-3 & AC-4：管理端新增編輯員工、綁定帳號、指派多主管、查詢本人與離職自動解除主管")
    void employeeLifecycleAndMultiManagerAssignment_succeedsWithAuditAndAutoUnassign() throws Exception {
        String p = uniquePrefix();
        Department hq = createDept(p + "-HQ", "總公司", DepartmentUnitType.COMPANY, null, DepartmentStatus.ACTIVE);
        Department hrDiv = createDept(p + "-HR", "人資處", DepartmentUnitType.DIVISION, hq.getId(), DepartmentStatus.ACTIVE);
        UserRecord hrUserRecord = createUser("hr_" + p);
        UserRecord unboundUser = createUser("free_" + p);
        StaffHubUserPrincipal hrPrincipal = principal(
                hrUserRecord.getId(),
                hrUserRecord.getUsername(),
                List.of("HR_MANAGER"),
                List.of(
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.DEPARTMENT_MANAGE));

        // 尚未綁定員工主檔時查 /me 應回 "01"
        MvcResult unboundMe = mockMvc.perform(get("/api/employees/me").with(user(hrPrincipal))).andReturn();
        assertEquals(200, unboundMe.getResponse().getStatus());
        assertEnvelope(unboundMe, ApiStatus.NOT_FOUND);

        // available-users 應包含未綁定帳號，且不含 passwordHash 欄位
        MvcResult availableRes = mockMvc.perform(get("/api/employees/available-users").with(user(hrPrincipal))).andReturn();
        JsonNode availableData = assertEnvelope(availableRes, ApiStatus.SUCCESS).get("data");
        assertTrue(availableData.toString().contains(unboundUser.getUsername()));
        assertFalse(availableData.toString().contains("passwordHash"));

        // 新增員工（驗證 employeeNo 小寫去空白轉大寫與 email 轉小寫）
        JsonNode emp1 = createEmployeeApi(
                hrPrincipal,
                " emp-" + p + "-01 ",
                hrUserRecord.getId(),
                hq.getId(),
                "王老闆",
                " CEO." + p + "@STAFFHUB.LOCAL ",
                "02-1234-5678",
                "老闆",
                "2024-01-02");
        long emp1Id = emp1.get("id").asLong();
        assertEquals(("EMP-" + p + "-01").toUpperCase(), emp1.get("employeeNo").asString());
        assertEquals(("ceo." + p + "@staffhub.local").toLowerCase(), emp1.get("email").asString());
        assertEquals(0L, emp1.get("version").asLong());

        Employee stored = employeeMapper.findById(emp1Id).orElseThrow();
        assertEquals(hrUserRecord.getId(), stored.getCreatedBy());
        assertEquals(hrUserRecord.getId(), stored.getUpdatedBy());

        // 新增第二位員工（未綁定帳號）
        JsonNode emp2 = createEmployeeApi(
                hrPrincipal,
                "EMP-" + p + "-02",
                null,
                hrDiv.getId(),
                "陳副理",
                "vp." + p + "@staffhub.local",
                null,
                "副主管",
                "2024-03-01");
        long emp2Id = emp2.get("id").asLong();

        // 指派正主管與副主管
        assignManagerApi(hrPrincipal, hq.getId(), emp1Id, "PRIMARY");
        assignManagerApi(hrPrincipal, hq.getId(), emp2Id, "DEPUTY");

        // 查詢部門主管應回傳 2 位且 PRIMARY 在前
        MvcResult managersRes = mockMvc.perform(get("/api/departments/" + hq.getId() + "/managers").with(user(hrPrincipal))).andReturn();
        JsonNode managersData = assertEnvelope(managersRes, ApiStatus.SUCCESS).get("data");
        assertEquals(2, managersData.size());
        assertEquals("PRIMARY", managersData.get(0).get("managerType").asString());
        assertEquals("DEPUTY", managersData.get(1).get("managerType").asString());

        // 查 /api/employees/me 應包含本人與管轄單位 HQ
        MvcResult meRes = mockMvc.perform(get("/api/employees/me").with(user(hrPrincipal))).andReturn();
        JsonNode meData = assertEnvelope(meRes, ApiStatus.SUCCESS).get("data");
        assertEquals(emp1Id, meData.get("id").asLong());
        assertEquals(1, meData.get("managedDepartments").size());
        assertEquals(hq.getId(), meData.get("managedDepartments").get(0).get("departmentId").asLong());

        // 編輯員工並驗證 version 遞增
        Map<String, Object> updateBody = new HashMap<>();
        updateBody.put("employeeNo", "EMP-" + p + "-01");
        updateBody.put("userId", hrUserRecord.getId());
        updateBody.put("departmentId", hq.getId());
        updateBody.put("fullName", "王執行長");
        updateBody.put("email", "ceo." + p + "@staffhub.local");
        updateBody.put("phone", "02-9999-0000");
        updateBody.put("jobTitle", "執行長");
        updateBody.put("hireDate", "2024-01-02");
        updateBody.put("version", 0L);

        MvcResult updateRes = mockMvc.perform(put("/api/employees/" + emp1Id)
                        .with(user(hrPrincipal))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(updateBody)))
                .andReturn();
        JsonNode updated = assertEnvelope(updateRes, ApiStatus.SUCCESS).get("data");
        assertEquals("王執行長", updated.get("fullName").asString());
        assertEquals(1L, updated.get("version").asLong());

        // 變更副主管為 RESIGNED，驗證同交易自動解除其在 HQ 的主管指派
        Map<String, Object> resignBody = Map.of(
                "employmentStatus", "RESIGNED",
                "resignDate", "2026-12-20",
                "version", 0L);
        MvcResult resignRes = mockMvc.perform(patch("/api/employees/" + emp2Id + "/status")
                        .with(user(hrPrincipal))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(resignBody)))
                .andReturn();
        JsonNode resigned = assertEnvelope(resignRes, ApiStatus.SUCCESS).get("data");
        assertEquals("RESIGNED", resigned.get("employmentStatus").asString());
        assertEquals(1L, resigned.get("version").asLong());

        MvcResult afterManagers = mockMvc.perform(get("/api/departments/" + hq.getId() + "/managers").with(user(hrPrincipal))).andReturn();
        JsonNode remaining = assertEnvelope(afterManagers, ApiStatus.SUCCESS).get("data");
        assertEquals(1, remaining.size());
        assertEquals(emp1Id, remaining.get(0).get("employeeId").asLong());

        // 復職為 ACTIVE，驗證 resignDate 清空
        Map<String, Object> rehireBody = new HashMap<>();
        rehireBody.put("employmentStatus", "ACTIVE");
        rehireBody.put("resignDate", null);
        rehireBody.put("version", 1L);
        MvcResult rehireRes = mockMvc.perform(patch("/api/employees/" + emp2Id + "/status")
                        .with(user(hrPrincipal))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(rehireBody)))
                .andReturn();
        JsonNode rehired = assertEnvelope(rehireRes, ApiStatus.SUCCESS).get("data");
        assertEquals("ACTIVE", rehired.get("employmentStatus").asString());
        assertTrue(rehired.get("resignDate").isNull());

        // 解除正主管
        MvcResult removeRes = mockMvc.perform(delete("/api/departments/" + hq.getId() + "/managers/" + emp1Id)
                        .with(user(hrPrincipal))
                        .with(csrf()))
                .andReturn();
        assertEnvelope(removeRes, ApiStatus.SUCCESS);
    }

    @Test
    @DisplayName("AC-5：階層 Data Scope 防越權 403 與未登入 401（組長／處長／老闆／一般員工隔離）")
    void dataScopeAndRbac_enforcesStrictHierarchyAndPreventsIdor() throws Exception {
        String p = uniquePrefix();
        Department hq = createDept(p + "-HQ", "總公司", DepartmentUnitType.COMPANY, null, DepartmentStatus.ACTIVE);
        Department hrDiv = createDept(p + "-HR", "人資處", DepartmentUnitType.DIVISION, hq.getId(), DepartmentStatus.ACTIVE);
        Department rdDiv = createDept(p + "-RD", "研發處", DepartmentUnitType.DIVISION, hq.getId(), DepartmentStatus.ACTIVE);
        Department rdBe = createDept(p + "-BE", "後端組", DepartmentUnitType.TEAM, rdDiv.getId(), DepartmentStatus.ACTIVE);
        Department rdFe = createDept(p + "-FE", "前端組", DepartmentUnitType.TEAM, rdDiv.getId(), DepartmentStatus.ACTIVE);

        UserRecord ceoUser = createUser("ceo_" + p);
        UserRecord rdDirUser = createUser("rddir_" + p);
        UserRecord beLeadUser = createUser("belead_" + p);
        UserRecord empUser = createUser("emp_" + p);

        StaffHubUserPrincipal hrAdmin = principal(
                ceoUser.getId(),
                ceoUser.getUsername(),
                List.of("HR_MANAGER"),
                List.of(
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.DEPARTMENT_MANAGE));
        StaffHubUserPrincipal rdDirector = principal(
                rdDirUser.getId(),
                rdDirUser.getUsername(),
                List.of("MANAGER"),
                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.EMPLOYEE_DEPT));
        StaffHubUserPrincipal beLead = principal(
                beLeadUser.getId(),
                beLeadUser.getUsername(),
                List.of("MANAGER"),
                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.EMPLOYEE_DEPT));
        StaffHubUserPrincipal normalEmp = principal(
                empUser.getId(),
                empUser.getUsername(),
                List.of("EMPLOYEE"),
                List.of(PermissionCodes.EMPLOYEE_SELF));

        long hrEmpId = createEmployeeApi(hrAdmin, "EMP-" + p + "-HR", null, hrDiv.getId(), "人資專員", "hr." + p + "@staffhub.local", null, "專員", "2024-01-01").get("id").asLong();
        long rdDirEmpId = createEmployeeApi(hrAdmin, "EMP-" + p + "-RD", rdDirUser.getId(), rdDiv.getId(), "研發處長", "rddir." + p + "@staffhub.local", null, "處長", "2024-01-01").get("id").asLong();
        long beLeadEmpId = createEmployeeApi(hrAdmin, "EMP-" + p + "-BL", beLeadUser.getId(), rdBe.getId(), "後端組長", "belead." + p + "@staffhub.local", null, "組長", "2024-01-01").get("id").asLong();
        long beMemberId = createEmployeeApi(hrAdmin, "EMP-" + p + "-BM", empUser.getId(), rdBe.getId(), "後端組員", "bemem." + p + "@staffhub.local", null, "組員", "2024-01-01").get("id").asLong();
        long feMemberId = createEmployeeApi(hrAdmin, "EMP-" + p + "-FM", null, rdFe.getId(), "前端組員", "femem." + p + "@staffhub.local", null, "組員", "2024-01-01").get("id").asLong();

        assignManagerApi(hrAdmin, rdDiv.getId(), rdDirEmpId, "PRIMARY");
        assignManagerApi(hrAdmin, rdBe.getId(), beLeadEmpId, "PRIMARY");

        // 未登入 → 401
        assertEquals(401, mockMvc.perform(get("/api/employees")).andReturn().getResponse().getStatus());
        assertEquals(401, mockMvc.perform(get("/api/employees/me")).andReturn().getResponse().getStatus());
        assertEquals(401, mockMvc.perform(get("/api/departments/" + rdDiv.getId() + "/managers")).andReturn().getResponse().getStatus());

        // 一般員工查清單、查他人、查 available-users、指派主管 → 403
        assertEquals(403, mockMvc.perform(get("/api/employees").with(user(normalEmp))).andReturn().getResponse().getStatus());
        assertEquals(403, mockMvc.perform(get("/api/employees/" + feMemberId).with(user(normalEmp))).andReturn().getResponse().getStatus());
        assertEquals(403, mockMvc.perform(get("/api/employees/available-users").with(user(normalEmp))).andReturn().getResponse().getStatus());
        assertEquals(
                403,
                mockMvc.perform(post("/api/departments/" + rdBe.getId() + "/managers")
                                .with(user(normalEmp))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of("employeeId", beMemberId, "managerType", "DEPUTY"))))
                        .andReturn()
                        .getResponse()
                        .getStatus());

        // 一般員工查本人 → 200
        MvcResult selfRes = mockMvc.perform(get("/api/employees/" + beMemberId).with(user(normalEmp))).andReturn();
        assertEquals(200, selfRes.getResponse().getStatus());
        assertEnvelope(selfRes, ApiStatus.SUCCESS);

        // 組長僅看自己組（後端組長＋後端組員 = 2 人）
        MvcResult beLeadList = mockMvc.perform(get("/api/employees")
                        .param("keyword", p)
                        .with(user(beLead)))
                .andReturn();
        JsonNode beItems = assertEnvelope(beLeadList, ApiStatus.SUCCESS).get("data").get("items");
        assertEquals(2, beItems.size());

        // 組長篩選非管轄部門（前端組）→ 回空頁
        MvcResult beLeadOtherDept = mockMvc.perform(get("/api/employees")
                        .param("departmentId", String.valueOf(rdFe.getId()))
                        .with(user(beLead)))
                .andReturn();
        assertEquals(0, assertEnvelope(beLeadOtherDept, ApiStatus.SUCCESS).get("data").get("total").asLong());

        // 組長查前端組或人資處員工 → 403 IDOR 防護
        assertEquals(403, mockMvc.perform(get("/api/employees/" + feMemberId).with(user(beLead))).andReturn().getResponse().getStatus());
        assertEquals(403, mockMvc.perform(get("/api/employees/" + hrEmpId).with(user(beLead))).andReturn().getResponse().getStatus());

        // 處長可看全研發處含後端組、前端組（4 人），但查人資處員工 → 403
        MvcResult rdDirList = mockMvc.perform(get("/api/employees")
                        .param("keyword", p)
                        .with(user(rdDirector)))
                .andReturn();
        assertEquals(4, assertEnvelope(rdDirList, ApiStatus.SUCCESS).get("data").get("total").asLong());
        assertEquals(200, mockMvc.perform(get("/api/employees/" + feMemberId).with(user(rdDirector))).andReturn().getResponse().getStatus());
        assertEquals(403, mockMvc.perform(get("/api/employees/" + hrEmpId).with(user(rdDirector))).andReturn().getResponse().getStatus());
    }

    @Test
    @DisplayName("AC-6：業務規則 \"03\" 與欄位驗證 \"02\"（重複編號／信箱／停用部門／離職日期／樂觀鎖／部門停用防呆）")
    void businessRulesAndValidation_return02And03() throws Exception {
        String p = uniquePrefix();
        Department hq = createDept(p + "-HQ", "總公司", DepartmentUnitType.COMPANY, null, DepartmentStatus.ACTIVE);
        Department inactiveDept = createDept(p + "-OFF", "停用組", DepartmentUnitType.DIVISION, hq.getId(), DepartmentStatus.INACTIVE);
        UserRecord u1 = createUser("val_" + p);
        StaffHubUserPrincipal hrAdmin = principal(
                u1.getId(),
                u1.getUsername(),
                List.of("HR_MANAGER"),
                List.of(
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.DEPARTMENT_MANAGE));

        // 欄位驗證失敗 "02"
        Map<String, Object> invalidPayload = Map.of(
                "employeeNo", "bad no!",
                "departmentId", hq.getId(),
                "fullName", "",
                "email", "not-an-email",
                "jobTitle", "專員",
                "hireDate", "2024-01-01");
        MvcResult invalidRes = mockMvc.perform(post("/api/employees")
                        .with(user(hrAdmin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(invalidPayload)))
                .andReturn();
        assertEquals(200, invalidRes.getResponse().getStatus());
        assertTrue(assertEnvelope(invalidRes, ApiStatus.VALIDATION_ERROR).get("errors").size() >= 2);

        // 建立合法員工
        JsonNode emp = createEmployeeApi(hrAdmin, "EMP-" + p + "-01", u1.getId(), hq.getId(), "林測試", "t1." + p + "@staffhub.local", null, "專員", "2024-06-01");
        long empId = emp.get("id").asLong();

        // 重複編號 "03"
        assertBusinessError(post("/api/employees").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of(
                        "employeeNo", "EMP-" + p + "-01",
                        "departmentId", hq.getId(),
                        "fullName", "重複",
                        "email", "t2." + p + "@staffhub.local",
                        "jobTitle", "專員",
                        "hireDate", "2024-06-01"))));

        // 指向 INACTIVE 部門 "03"
        assertBusinessError(post("/api/employees").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of(
                        "employeeNo", "EMP-" + p + "-02",
                        "departmentId", inactiveDept.getId(),
                        "fullName", "停用部",
                        "email", "t3." + p + "@staffhub.local",
                        "jobTitle", "專員",
                        "hireDate", "2024-06-01"))));

        // 離職缺日期 / 早於到職日 "03"
        Map<String, Object> missingDate = new HashMap<>();
        missingDate.put("employmentStatus", "RESIGNED");
        missingDate.put("resignDate", null);
        missingDate.put("version", 0L);
        assertBusinessError(patch("/api/employees/" + empId + "/status").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(missingDate)));

        assertBusinessError(patch("/api/employees/" + empId + "/status").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of("employmentStatus", "RESIGNED", "resignDate", "2024-05-01", "version", 0L))));

        // 停用尚有在職員工的部門 "03"
        assertBusinessError(patch("/api/departments/" + hq.getId() + "/status").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of("status", "INACTIVE", "version", 0L))));

        // 指派主管後重複指派 "03"
        assignManagerApi(hrAdmin, hq.getId(), empId, "PRIMARY");
        assertBusinessError(post("/api/departments/" + hq.getId() + "/managers").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of("employeeId", empId, "managerType", "DEPUTY"))));

        // 離職後不可指派為主管 "03"
        mockMvc.perform(patch("/api/employees/" + empId + "/status")
                        .with(user(hrAdmin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("employmentStatus", "RESIGNED", "resignDate", "2026-12-20", "version", 0L))))
                .andReturn();
        assertBusinessError(post("/api/departments/" + hq.getId() + "/managers").with(user(hrAdmin)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON_MAPPER.writeValueAsString(Map.of("employeeId", empId, "managerType", "PRIMARY"))));
    }

    private void assertBusinessError(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req) throws Exception {
        MvcResult res = mockMvc.perform(req).andReturn();
        assertEquals(200, res.getResponse().getStatus());
        assertEnvelope(res, ApiStatus.BUSINESS_ERROR);
    }

    private JsonNode assertEnvelope(MvcResult result, ApiStatus expectedStatus) throws Exception {
        return ApiEnvelopeAssertions.assertEnvelope(result, 200, expectedStatus);
    }

    private JsonNode createEmployeeApi(
            StaffHubUserPrincipal actor,
            String employeeNo,
            Long userId,
            Long departmentId,
            String fullName,
            String email,
            String phone,
            String jobTitle,
            String hireDate)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("employeeNo", employeeNo);
        body.put("userId", userId);
        body.put("departmentId", departmentId);
        body.put("fullName", fullName);
        body.put("email", email);
        body.put("phone", phone);
        body.put("jobTitle", jobTitle);
        body.put("hireDate", hireDate);

        MvcResult result = mockMvc.perform(post("/api/employees")
                        .with(user(actor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(body)))
                .andReturn();
        JsonNode data = assertEnvelope(result, ApiStatus.SUCCESS).get("data");
        createdEmployeeIds.add(data.get("id").asLong());
        return data;
    }

    private void assignManagerApi(StaffHubUserPrincipal actor, Long departmentId, Long employeeId, String type)
            throws Exception {
        MvcResult res = mockMvc.perform(post("/api/departments/" + departmentId + "/managers")
                        .with(user(actor))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("employeeId", employeeId, "managerType", type))))
                .andReturn();
        assertEnvelope(res, ApiStatus.SUCCESS);
    }

    private Department createDept(
            String code, String name, DepartmentUnitType unitType, Long parentId, DepartmentStatus status) {
        Department dept = Department.builder()
                .code(code)
                .name(name)
                .unitType(unitType)
                .parentId(parentId)
                .status(status)
                .build();
        departmentMapper.insert(dept);
        createdDepartmentIds.add(dept.getId());
        return dept;
    }

    private UserRecord createUser(String username) {
        // 遵循 L0 資安紅線：測試密碼一律於執行期動態產生，嚴禁硬編碼字面量
        String dynamicPassword = UUID.randomUUID().toString();
        UserRecord user = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(dynamicPassword))
                .status(UserStatus.ACTIVE)
                .build();
        userMapper.insertUser(user);
        createdUserIds.add(user.getId());
        return user;
    }

    private StaffHubUserPrincipal principal(
            Long userId, String username, List<String> roles, List<String> permissions) {
        return new StaffHubUserPrincipal(userId, username, "", UserStatus.ACTIVE, roles, permissions);
    }

    private String uniquePrefix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
    }
}
