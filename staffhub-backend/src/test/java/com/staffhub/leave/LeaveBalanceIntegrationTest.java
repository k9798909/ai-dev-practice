package com.staffhub.leave;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec-013 假別額度管理整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-013 假別額度管理整合測試")
class LeaveBalanceIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long companyId;
    private Long teamAId;
    private Long teamBId;
    private Long empUserId;
    private Long empId;
    private Long mgrUserId;
    private Long mgrEmpId;
    private Long otherEmpUserId;
    private Long otherEmpId;
    private Long hrUserId;

    @BeforeEach
    void setupFixtures() {
        cleanup();
        companyId = insertDept("LB_HQ", "額度測試公司", "COMPANY", null);
        teamAId = insertDept("LB_TEAMA", "額度測試A組", "TEAM", companyId);
        teamBId = insertDept("LB_TEAMB", "額度測試B組", "TEAM", companyId);

        empUserId = insertUser("lb_emp");
        empId = insertEmployee("LB_E001", empUserId, teamAId, "王額度", "lb_e001@test.local", "ACTIVE");

        mgrUserId = insertUser("lb_mgr");
        mgrEmpId = insertEmployee("LB_M001", mgrUserId, teamAId, "林主管", "lb_m001@test.local", "ACTIVE");
        jdbcTemplate.update(
                "INSERT INTO department_managers (department_id, employee_id, manager_type) VALUES (?, ?, 'PRIMARY')",
                teamAId, mgrEmpId);

        otherEmpUserId = insertUser("lb_other");
        otherEmpId = insertEmployee("LB_E002", otherEmpUserId, teamBId, "陳他組", "lb_e002@test.local", "ACTIVE");

        hrUserId = insertUser("lb_hr");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update(
                "DELETE FROM notifications WHERE recipient_user_id IN (SELECT id FROM users WHERE username LIKE 'lb_%')");
        jdbcTemplate.update(
                "DELETE FROM audit_log_details WHERE audit_log_id IN (SELECT id FROM audit_logs WHERE target_type IN ('LEAVE_BALANCE','LEAVE_REQUEST') AND (target_label LIKE 'LB_%' OR target_label LIKE '%-BATCH'))");
        jdbcTemplate.update(
                "DELETE FROM audit_logs WHERE target_type IN ('LEAVE_BALANCE','LEAVE_REQUEST') AND (target_label LIKE 'LB_%' OR target_label LIKE '%-BATCH')");
        jdbcTemplate.update(
                "DELETE FROM leave_balance_logs WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LB_%')");
        jdbcTemplate.update(
                "DELETE FROM leave_balances WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LB_%')");
        jdbcTemplate.update(
                "DELETE FROM leave_requests WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LB_%')");
        jdbcTemplate.update(
                "DELETE FROM department_managers WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LB_%')");
        jdbcTemplate.update("DELETE FROM employees WHERE employee_no LIKE 'LB_%'");
        jdbcTemplate.update("DELETE FROM users WHERE username LIKE 'lb_%'");
        jdbcTemplate.update("DELETE FROM departments WHERE code LIKE 'LB_%'");
    }

    @Test
    @DisplayName("AC-6：V15 權限與選單種子存在，未登入 401、權限隔離 403")
    void seedsAndRbacGuards() throws Exception {
        Integer permCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM role_permissions rp JOIN roles r ON r.id = rp.role_id JOIN permissions p ON p.id = rp.permission_id "
                        + "WHERE p.code = 'leave:manage' AND r.code IN ('HR_STAFF','HR_MANAGER')",
                Integer.class);
        assertEquals(2, permCount);

        Integer menuCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menus WHERE code IN ('my-leave-balances','hr-leave-balances')",
                Integer.class);
        assertEquals(2, menuCount);

        mockMvc.perform(get("/api/leaves/balances/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/hr/leave-balances")).andExpect(status().isUnauthorized());

        StaffHubUserPrincipal emp = principalOf(empUserId, "lb_emp", List.of(PermissionCodes.LEAVE_SELF));
        mockMvc.perform(get("/api/hr/leave-balances").with(user(emp))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/leaves/balances/team").with(user(emp))).andExpect(status().isForbidden());

        StaffHubUserPrincipal hrReadOnly = principalOf(hrUserId, "lb_hr", List.of(PermissionCodes.LEAVE_READ));
        mockMvc.perform(post("/api/hr/leave-balances/adjust")
                        .with(user(hrReadOnly))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "employeeId", empId,
                                "year", 2026,
                                "leaveType", "ANNUAL",
                                "entitledDays", 10,
                                "reason", "無權測試"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("AC-1~AC-5：核給／送單預佔／超額擋單／核准實扣／撤回與退回釋放／跨年度拆算／批次初始化")
    void fullLifecycleAndGuards() throws Exception {
        StaffHubUserPrincipal hr = principalOf(
                hrUserId, "lb_hr", List.of(PermissionCodes.LEAVE_READ, PermissionCodes.LEAVE_MANAGE));
        StaffHubUserPrincipal emp = principalOf(empUserId, "lb_emp", List.of(PermissionCodes.LEAVE_SELF));
        StaffHubUserPrincipal mgr = principalOf(
                mgrUserId, "lb_mgr", List.of(PermissionCodes.LEAVE_SELF, PermissionCodes.LEAVE_APPROVE));

        // 1. HR 批次初始化 2026 特休 3.0 天（僅 LB_TEAMA）
        JsonNode batchRes = readData(mockMvc.perform(post("/api/hr/leave-balances/batch-init")
                        .with(user(hr))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "year", 2026,
                                "leaveType", "ANNUAL",
                                "defaultEntitledDays", 3.0,
                                "departmentId", teamAId))))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(2, batchRes.path("createdCount").asInt());
        assertEquals(0, batchRes.path("skippedCount").asInt());

        // 重複執行批次初始化應略過已存在紀錄
        JsonNode batchSkipRes = readData(mockMvc.perform(post("/api/hr/leave-balances/batch-init")
                        .with(user(hr))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "year", 2026,
                                "leaveType", "ANNUAL",
                                "defaultEntitledDays", 10.0,
                                "departmentId", teamAId))))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(0, batchSkipRes.path("createdCount").asInt());
        assertEquals(2, batchSkipRes.path("skippedCount").asInt());

        // 2. 員工查詢本人額度，確認僅本人且 remaining=3.0
        JsonNode myBalances = readData(mockMvc.perform(get("/api/leaves/balances/me")
                        .param("year", "2026")
                        .with(user(emp)))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(1, myBalances.size());
        long balanceId = myBalances.get(0).path("id").asLong();
        assertDecimal("3.0", myBalances.get(0).path("remainingDays"));

        // 3. 主管查詢團隊額度僅能看到 teamA 員工，不可看到 teamB
        JsonNode teamBalances = readData(mockMvc.perform(get("/api/leaves/balances/team")
                        .param("year", "2026")
                        .with(user(mgr)))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(2, teamBalances.path("total").asLong());

        // 4. 送出 2.0 天特休（2026-12-28 週一 ~ 2026-12-29 週二）-> pending=2.0, remaining=1.0
        JsonNode leave1 = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(emp))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", "2026-12-28",
                                "startPeriod", "FULL",
                                "endDate", "2026-12-29",
                                "endPeriod", "FULL",
                                "reason", "額度預佔測試"))))
                .andExpect(status().isOk())
                .andReturn());
        long leave1Id = leave1.path("id").asLong();
        int leave1Version = leave1.path("version").asInt();

        JsonNode afterReserve = getBalance(emp, 2026);
        assertDecimal("2.0", afterReserve.path("pendingDays"));
        assertDecimal("1.0", afterReserve.path("remainingDays"));

        // 5. 再申請 1.5 天應因餘額不足回 03
        MvcResult overRes = mockMvc.perform(post("/api/leaves")
                        .with(user(emp))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", "2026-12-30",
                                "startPeriod", "FULL",
                                "endDate", "2026-12-31",
                                "endPeriod", "AM",
                                "reason", "超額申請測試"))))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(
                ApiStatus.BUSINESS_ERROR.getCode(),
                JSON_MAPPER.readTree(overRes.getResponse().getContentAsString()).path("status").asString());

        // 6. HR 試圖把核給天數調低到 1.5（小於 pending 2.0）應被擋
        MvcResult badAdjust = mockMvc.perform(post("/api/hr/leave-balances/adjust")
                        .with(user(hr))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "employeeId", empId,
                                "year", 2026,
                                "leaveType", "ANNUAL",
                                "entitledDays", 1.5,
                                "reason", "過低調整測試"))))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(
                ApiStatus.BUSINESS_ERROR.getCode(),
                JSON_MAPPER.readTree(badAdjust.getResponse().getContentAsString()).path("status").asString());

        // 7. 主管核准 leave1 -> pending=0.0, used=2.0, remaining=1.0
        readData(mockMvc.perform(post("/api/leaves/{id}/approve", leave1Id)
                        .with(user(mgr))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("version", leave1Version, "reviewComment", "同意"))))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode afterCommit = getBalance(emp, 2026);
        assertDecimal("0.0", afterCommit.path("pendingDays"));
        assertDecimal("2.0", afterCommit.path("usedDays"));
        assertDecimal("1.0", afterCommit.path("remainingDays"));

        // 8. 跨年度測試：先為 2027 開帳 2.0 天，送出 2026-12-31 (FULL) ~ 2027-01-01 (FULL) -> 2026 佔 1.0、2027 佔 1.0
        readData(mockMvc.perform(post("/api/hr/leave-balances/adjust")
                        .with(user(hr))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "employeeId", empId,
                                "year", 2027,
                                "leaveType", "ANNUAL",
                                "entitledDays", 2.0,
                                "reason", "2027 開帳"))))
                .andExpect(status().isOk())
                .andReturn());

        JsonNode crossLeave = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(emp))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", "2026-12-31",
                                "startPeriod", "FULL",
                                "endDate", "2027-01-01",
                                "endPeriod", "FULL",
                                "reason", "跨年請假測試"))))
                .andExpect(status().isOk())
                .andReturn());
        assertDecimal("1.0", getBalance(emp, 2026).path("pendingDays"));
        assertDecimal("1.0", getBalance(emp, 2027).path("pendingDays"));

        // 9. 申請人撤回跨年單 -> 兩年度預佔皆釋放
        readData(mockMvc.perform(post("/api/leaves/{id}/cancel", crossLeave.path("id").asLong())
                        .with(user(emp))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("version", crossLeave.path("version").asInt()))))
                .andExpect(status().isOk())
                .andReturn());
        assertDecimal("0.0", getBalance(emp, 2026).path("pendingDays"));
        assertDecimal("0.0", getBalance(emp, 2027).path("pendingDays"));

        // 10. 額度流水可查（GRANT + RESERVE + COMMIT + RESERVE + RELEASE = 5 筆）
        JsonNode logs = readData(mockMvc.perform(get("/api/hr/leave-balances/{id}/logs", balanceId)
                        .with(user(hr)))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(5, logs.path("total").asLong());
        assertTrue(logs.path("items").size() == 5);
    }

    private JsonNode getBalance(StaffHubUserPrincipal emp, int year) throws Exception {
        JsonNode list = readData(mockMvc.perform(get("/api/leaves/balances/me")
                        .param("year", String.valueOf(year))
                        .with(user(emp)))
                .andExpect(status().isOk())
                .andReturn());
        assertEquals(1, list.size());
        return list.get(0);
    }

    private JsonNode readData(MvcResult result) throws Exception {
        JsonNode root = JSON_MAPPER.readTree(result.getResponse().getContentAsString());
        assertEquals(ApiStatus.SUCCESS.getCode(), root.path("status").asString(), root.toPrettyString());
        return root.path("data");
    }

    private static void assertDecimal(String expected, JsonNode actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(actual.asString())));
    }

    private StaffHubUserPrincipal principalOf(Long id, String username, List<String> permissions) {
        return new StaffHubUserPrincipal(id, username, "N/A", UserStatus.ACTIVE, List.of(), permissions);
    }

    private Long insertDept(String code, String name, String unitType, Long parentId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO departments (code, name, unit_type, parent_id, status) VALUES (?, ?, ?, ?, 'ACTIVE') RETURNING id",
                Long.class, code, name, unitType, parentId);
    }

    private Long insertUser(String username) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (username, password_hash, status) VALUES (?, 'hashed', 'ACTIVE') RETURNING id",
                Long.class, username);
    }

    private Long insertEmployee(
            String empNo, Long userId, Long deptId, String name, String email, String employmentStatus) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO employees (employee_no, user_id, department_id, full_name, email, job_title, employment_status, hire_date) "
                        + "VALUES (?, ?, ?, ?, ?, '工程師', ?, DATE '2024-01-01') RETURNING id",
                Long.class, empNo, userId, deptId, name, email, employmentStatus);
    }
}
