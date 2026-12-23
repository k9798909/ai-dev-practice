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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec-012 HR 請假月報查詢與 CSV 匯出整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-012 HR 請假月報與 CSV 匯出整合測試")
class LeaveMonthlyReportIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long companyId;
    private Long teamId;
    private Long emp1Id;
    private Long emp2Id;
    private Long resignedEmpId;
    private Long hrUserId;

    @BeforeEach
    void setupFixtures() {
        cleanup();
        companyId = insertDept("LMR_HQ", "月報測試公司", "COMPANY", null);
        teamId = insertDept("LMR_TEAM", "月報測試組", "TEAM", companyId);

        Long u1 = insertUser("lmr_emp1");
        emp1Id = insertEmployee("LMR_E001", u1, teamId, "王月報", "lmr_e001@test.local", "ACTIVE");

        Long u2 = insertUser("lmr_emp2");
        emp2Id = insertEmployee("LMR_E002", u2, teamId, "李無假", "lmr_e002@test.local", "ACTIVE");

        Long u3 = insertUser("lmr_emp3");
        resignedEmpId = insertEmployee("LMR_E003", u3, teamId, "陳離職", "lmr_e003@test.local", "RESIGNED");

        hrUserId = insertUser("lmr_hr");

        // 跨月核准特休：2026-11-30 (FULL) ~ 2026-12-02 (AM) -> 12月計 1.5 天
        insertLeave("LMR-20261130-0001", emp1Id, teamId, "ANNUAL",
                LocalDate.of(2026, 11, 30), "FULL", LocalDate.of(2026, 12, 2), "AM", "2.5", "APPROVED");
        // 待審中病假：2026-12-03 (AM) -> 0.5 天
        insertLeave("LMR-20261203-0001", emp1Id, teamId, "SICK",
                LocalDate.of(2026, 12, 3), "AM", LocalDate.of(2026, 12, 3), "AM", "0.5", "PENDING");
        // 已離職員工在 12 月有核准病假 1.0 天 -> 應被納入統計
        insertLeave("LMR-20261207-0001", resignedEmpId, teamId, "SICK",
                LocalDate.of(2026, 12, 7), "FULL", LocalDate.of(2026, 12, 7), "FULL", "1.0", "APPROVED");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM audit_logs WHERE target_type = 'LEAVE_MONTHLY_REPORT'");
        jdbcTemplate.update("DELETE FROM leave_requests WHERE request_no LIKE 'LMR-%'");
        jdbcTemplate.update("DELETE FROM employees WHERE employee_no LIKE 'LMR_%'");
        jdbcTemplate.update("DELETE FROM users WHERE username LIKE 'lmr_%'");
        jdbcTemplate.update("DELETE FROM departments WHERE code LIKE 'LMR_%'");
    }

    @Test
    @DisplayName("V14 選單種子存在，且未登入回 401、非 leave:read 回 403、格式錯誤回 02")
    void authAndValidationAndMenuSeed() throws Exception {
        Integer menuCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_menus WHERE code = 'hr-leave-monthly-report' AND required_any_permissions = 'leave:read'",
                Integer.class);
        assertEquals(1, menuCount);

        mockMvc.perform(get("/api/hr/leaves/monthly-report")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/hr/leaves/monthly-report/export")).andExpect(status().isUnauthorized());

        StaffHubUserPrincipal empPrincipal = principalOf(999L, "emp", List.of(PermissionCodes.LEAVE_SELF));
        mockMvc.perform(get("/api/hr/leaves/monthly-report").with(user(empPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/hr/leaves/monthly-report/export").with(user(empPrincipal)))
                .andExpect(status().isForbidden());

        StaffHubUserPrincipal hrPrincipal = principalOf(hrUserId, "lmr_hr", List.of(PermissionCodes.LEAVE_READ));
        MvcResult invalidJson = mockMvc.perform(get("/api/hr/leaves/monthly-report")
                        .param("month", "2026-13")
                        .with(user(hrPrincipal)))
                .andReturn();
        assertEquals(ApiStatus.VALIDATION_ERROR.getCode(), readBody(invalidJson).path("status").asString());

        MvcResult invalidExport = mockMvc.perform(get("/api/hr/leaves/monthly-report/export")
                        .param("month", "bad")
                        .with(user(hrPrincipal)))
                .andReturn();
        assertEquals(ApiStatus.VALIDATION_ERROR.getCode(), readBody(invalidExport).path("status").asString());
    }

    @Test
    @DisplayName("真實 PostgreSQL 查詢跨月拆算、NO_LEAVE 篩選、UTF-8 BOM CSV 匯出與 EXPORT 稽核落庫")
    void reportAggregationAndCsvExportAndAudit() throws Exception {
        StaffHubUserPrincipal hrPrincipal = principalOf(hrUserId, "lmr_hr", List.of(PermissionCodes.LEAVE_READ));

        MvcResult reportRes = mockMvc.perform(get("/api/hr/leaves/monthly-report")
                        .param("month", "2026-12")
                        .param("departmentId", String.valueOf(companyId))
                        .param("attendance", "ALL")
                        .with(user(hrPrincipal)))
                .andReturn();
        JsonNode reportRoot = readBody(reportRes);
        assertEquals(ApiStatus.SUCCESS.getCode(), reportRoot.path("status").asString());
        JsonNode data = reportRoot.path("data");
        assertEquals(3, data.path("summary").path("totalEmployees").asInt());
        assertEquals(2, data.path("summary").path("employeesWithLeave").asInt());
        assertEquals(1, data.path("summary").path("employeesWithoutLeave").asInt());
        assertEquals("2.5", data.path("summary").path("totalApprovedDays").asString());
        assertEquals("0.5", data.path("summary").path("totalPendingDays").asString());
        assertEquals(3, data.path("total").asInt());

        MvcResult noLeaveRes = mockMvc.perform(get("/api/hr/leaves/monthly-report")
                        .param("month", "2026-12")
                        .param("departmentId", String.valueOf(companyId))
                        .param("attendance", "NO_LEAVE")
                        .with(user(hrPrincipal)))
                .andReturn();
        JsonNode noLeaveRoot = readBody(noLeaveRes);
        assertEquals(ApiStatus.SUCCESS.getCode(), noLeaveRoot.path("status").asString());
        JsonNode noLeaveData = noLeaveRoot.path("data");
        assertEquals(1, noLeaveData.path("total").asInt());
        assertEquals("LMR_E002", noLeaveData.path("items").get(0).path("employeeNo").asString());

        MvcResult exportRes = mockMvc.perform(get("/api/hr/leaves/monthly-report/export")
                        .param("month", "2026-12")
                        .param("departmentId", String.valueOf(companyId))
                        .with(user(hrPrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        String csv = new String(exportRes.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF工號,姓名,部門"));
        assertTrue(csv.contains("LMR_E001,王月報,月報測試組,在職,1.5,1"));
        assertTrue(csv.contains("LMR_E002,李無假,月報測試組,在職,0,0"));
        assertTrue(csv.contains("LMR_E003,陳離職,月報測試組,已離職,1,1"));

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE module = 'LEAVE' AND action = 'EXPORT' AND target_type = 'LEAVE_MONTHLY_REPORT' AND target_label = '2026-12'",
                Integer.class);
        assertEquals(1, auditCount);
    }

    private StaffHubUserPrincipal principalOf(Long id, String username, List<String> permissions) {
        return new StaffHubUserPrincipal(id, username, "pw", UserStatus.ACTIVE, false, List.of("HR_STAFF"), permissions);
    }

    private JsonNode readBody(MvcResult result) throws Exception {
        return JSON_MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private Long insertDept(String code, String name, String unitType, Long parentId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO departments (code, name, unit_type, parent_id, status) VALUES (?, ?, ?, ?, 'ACTIVE') RETURNING id",
                Long.class,
                code,
                name,
                unitType,
                parentId);
    }

    private Long insertUser(String username) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (username, password_hash, status) VALUES (?, 'hash', 'ACTIVE') RETURNING id",
                Long.class,
                username);
    }

    private Long insertEmployee(
            String no, Long userId, Long deptId, String fullName, String email, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO employees (employee_no, user_id, department_id, full_name, email, job_title, employment_status, hire_date) VALUES (?, ?, ?, ?, ?, '測試', ?, DATE '2024-01-01') RETURNING id",
                Long.class,
                no,
                userId,
                deptId,
                fullName,
                email,
                status);
    }

    private void insertLeave(
            String requestNo,
            Long empId,
            Long deptId,
            String leaveType,
            LocalDate startDate,
            String startPeriod,
            LocalDate endDate,
            String endPeriod,
            String totalDays,
            String status) {
        jdbcTemplate.update(
                "INSERT INTO leave_requests (request_no, employee_id, department_id, leave_type, start_date, start_period, end_date, end_period, total_days, reason, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS DECIMAL(5,1)), '整合測試', ?)",
                requestNo,
                empId,
                deptId,
                leaveType,
                startDate,
                startPeriod,
                endDate,
                endPeriod,
                totalDays,
                status);
    }
}
