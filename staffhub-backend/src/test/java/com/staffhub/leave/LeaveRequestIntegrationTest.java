package com.staffhub.leave;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.infra.ApiEnvelopeAssertions;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Spec-010 請假單申請與主管簽核整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-010 請假單申請與主管簽核整合測試")
class LeaveRequestIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private static final LocalDate MON = LocalDate.of(2026, 12, 21);
    private static final LocalDate TUE = LocalDate.of(2026, 12, 22);
    private static final LocalDate WED = LocalDate.of(2026, 12, 23);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 19);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long companyId;
    private Long divAId;
    private Long teamAId;
    private Long divBId;

    private Long empAUserId;
    private Long empAId;
    private Long mgrAUserId;
    private Long mgrAId;
    private Long mgrBUserId;
    private Long mgrBId;
    private Long hrUserId;
    private Long itAdminUserId;

    @BeforeEach
    void setupFixtures() {
        cleanup();
        companyId = insertDept("LV_IT_HQ", "測試公司", "COMPANY", null);
        divAId = insertDept("LV_IT_DIVA", "測試A處", "DIVISION", companyId);
        teamAId = insertDept("LV_IT_TEAMA", "測試A組", "TEAM", divAId);
        divBId = insertDept("LV_IT_DIVB", "測試B處", "DIVISION", companyId);

        empAUserId = insertUser("lv_it_emp_a");
        empAId = insertEmployee("LV_E001", empAUserId, teamAId, "員工A", "lv_e001@test.local");

        mgrAUserId = insertUser("lv_it_mgr_a");
        mgrAId = insertEmployee("LV_M001", mgrAUserId, divAId, "主管A", "lv_m001@test.local");
        jdbcTemplate.update(
                "INSERT INTO department_managers (department_id, employee_id, manager_type) VALUES (?, ?, 'PRIMARY')",
                divAId,
                mgrAId);

        mgrBUserId = insertUser("lv_it_mgr_b");
        mgrBId = insertEmployee("LV_M002", mgrBUserId, divBId, "主管B", "lv_m002@test.local");
        jdbcTemplate.update(
                "INSERT INTO department_managers (department_id, employee_id, manager_type) VALUES (?, ?, 'PRIMARY')",
                divBId,
                mgrBId);

        hrUserId = insertUser("lv_it_hr");
        itAdminUserId = insertUser("lv_it_admin");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update(
                "DELETE FROM audit_log_details WHERE audit_log_id IN (SELECT id FROM audit_logs WHERE module = 'LEAVE' AND target_label LIKE 'LV-%')");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE module = 'LEAVE' AND target_label LIKE 'LV-%'");
        jdbcTemplate.update(
                "DELETE FROM leave_requests WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LV_%')");
        jdbcTemplate.update(
                "DELETE FROM department_managers WHERE employee_id IN (SELECT id FROM employees WHERE employee_no LIKE 'LV_%')");
        jdbcTemplate.update("DELETE FROM employees WHERE employee_no LIKE 'LV_%'");
        jdbcTemplate.update("DELETE FROM departments WHERE code LIKE 'LV_IT_%'");
        jdbcTemplate.update("DELETE FROM users WHERE username LIKE 'lv_it_%'");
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
                "INSERT INTO users (username, password_hash, status) VALUES (?, 'N/A', 'ACTIVE') RETURNING id",
                Long.class,
                username);
    }

    private Long insertEmployee(String empNo, Long userId, Long deptId, String fullName, String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO employees (employee_no, user_id, department_id, full_name, email, job_title, employment_status, hire_date) "
                        + "VALUES (?, ?, ?, ?, ?, '工程師', 'ACTIVE', '2026-01-01') RETURNING id",
                Long.class,
                empNo,
                userId,
                deptId,
                fullName,
                email);
    }

    private StaffHubUserPrincipal principal(Long userId, String username, List<String> permissions) {
        return new StaffHubUserPrincipal(userId, username, "N/A", UserStatus.ACTIVE, List.of(), permissions);
    }

    private JsonNode readData(MvcResult result) throws Exception {
        return JSON_MAPPER.readTree(result.getResponse().getContentAsString()).path("data");
    }

    @Test
    @DisplayName("AC-1 & AC-2 & AC-7：送出、半日不重疊、重疊／無效假別／週末拒絕、未登入 401 與稽核明細")
    void createValidateOverlapAndAudit() throws Exception {
        MvcResult unauth = mockMvc.perform(get("/api/leaves/me")).andReturn();
        ApiEnvelopeAssertions.assertEnvelope(unauth, 401, ApiStatus.UNAUTHORIZED);

        StaffHubUserPrincipal empA = principal(empAUserId, "lv_it_emp_a", List.of(PermissionCodes.LEAVE_SELF));

        // 1. 合法上午半日假
        MvcResult createAm = mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", MON.toString(),
                                "startPeriod", "AM",
                                "endDate", MON.toString(),
                                "endPeriod", "AM",
                                "reason", "個人行程"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(createAm, 200, ApiStatus.SUCCESS);
        JsonNode createdData = readData(createAm);
        assertTrue(createdData.path("requestNo").asText().startsWith("LV-"));
        assertEquals(0.5, createdData.path("totalDays").asDouble(), 0.001);
        assertEquals("PENDING", createdData.path("status").asText());

        // 2. 同日下午半日假應允許（不重疊）
        MvcResult createPm = mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "PERSONAL",
                                "startDate", MON.toString(),
                                "startPeriod", "PM",
                                "endDate", MON.toString(),
                                "endPeriod", "PM",
                                "reason", "下午辦事"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(createPm, 200, ApiStatus.SUCCESS);

        // 3. 同日全日假應因重疊被拒絕
        MvcResult overlap = mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "SICK",
                                "startDate", MON.toString(),
                                "startPeriod", "FULL",
                                "endDate", MON.toString(),
                                "endPeriod", "FULL",
                                "reason", "重複申請"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(overlap, 200, ApiStatus.BUSINESS_ERROR);

        // 4. 無效假別拒絕
        MvcResult badType = mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "UNKNOWN_TYPE",
                                "startDate", TUE.toString(),
                                "startPeriod", "FULL",
                                "endDate", TUE.toString(),
                                "endPeriod", "FULL",
                                "reason", "無效假別"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(badType, 200, ApiStatus.BUSINESS_ERROR);

        // 5. 僅週末拒絕
        MvcResult weekend = mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", SAT.toString(),
                                "startPeriod", "FULL",
                                "endDate", SAT.toString(),
                                "endPeriod", "FULL",
                                "reason", "週末測試"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(weekend, 200, ApiStatus.BUSINESS_ERROR);

        // 6. 確認稽核日誌與中文明細表已寫入
        Integer detailCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log_details d JOIN audit_logs l ON l.id = d.audit_log_id "
                        + "WHERE l.module = 'LEAVE' AND l.target_label = ? AND d.field_label = '請假單號'",
                Integer.class,
                createdData.path("requestNo").asText());
        assertEquals(1, detailCount);
    }

    @Test
    @DisplayName("AC-3 & AC-4 & AC-5 & AC-6：主管子樹簽核、防 IDOR、嚴禁自簽、樂觀鎖、撤回與人資唯讀查詢")
    void approvalIdorSelfApprovalCancelAndHrRead() throws Exception {
        StaffHubUserPrincipal empA = principal(empAUserId, "lv_it_emp_a", List.of(PermissionCodes.LEAVE_SELF));
        StaffHubUserPrincipal mgrA = principal(
                mgrAUserId, "lv_it_mgr_a", List.of(PermissionCodes.LEAVE_SELF, PermissionCodes.LEAVE_APPROVE));
        StaffHubUserPrincipal mgrB = principal(
                mgrBUserId, "lv_it_mgr_b", List.of(PermissionCodes.LEAVE_SELF, PermissionCodes.LEAVE_APPROVE));
        StaffHubUserPrincipal hr = principal(hrUserId, "lv_it_hr", List.of(PermissionCodes.LEAVE_READ));
        StaffHubUserPrincipal itAdmin = principal(itAdminUserId, "lv_it_admin", List.of(PermissionCodes.SYSTEM_ADMIN));

        // 員工 A 送出 1 筆（供主管 A 核准）
        JsonNode leave1 = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", MON.toString(),
                                "startPeriod", "FULL",
                                "endDate", MON.toString(),
                                "endPeriod", "FULL",
                                "reason", "核准測試"))))
                .andReturn());
        long leave1Id = leave1.path("id").asLong();
        int leave1Version = leave1.path("version").asInt();

        // 員工 A 送出第 2 筆（供退回測試）
        JsonNode leave2 = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "SICK",
                                "startDate", TUE.toString(),
                                "startPeriod", "FULL",
                                "endDate", TUE.toString(),
                                "endPeriod", "FULL",
                                "reason", "退回測試"))))
                .andReturn());
        long leave2Id = leave2.path("id").asLong();
        int leave2Version = leave2.path("version").asInt();

        // 員工 A 送出第 3 筆（供撤回測試）
        JsonNode leave3 = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "PERSONAL",
                                "startDate", WED.toString(),
                                "startPeriod", "FULL",
                                "endDate", WED.toString(),
                                "endPeriod", "FULL",
                                "reason", "撤回測試"))))
                .andReturn());
        long leave3Id = leave3.path("id").asLong();
        int leave3Version = leave3.path("version").asInt();

        // 主管 B（非管轄部門）不可檢視或簽核（IDOR -> 403）
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(get("/api/leaves/" + leave1Id).with(user(mgrB))).andReturn(),
                403,
                ApiStatus.FORBIDDEN);
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/leaves/" + leave1Id + "/approve")
                                .with(user(mgrB))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of("version", leave1Version))))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);

        // 主管 A 核准（成功，且狀態變為 APPROVED）
        MvcResult approvedRes = mockMvc.perform(post("/api/leaves/" + leave1Id + "/approve")
                        .with(user(mgrA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "version", leave1Version, "reviewComment", "同意"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(approvedRes, 200, ApiStatus.SUCCESS);
        assertEquals("APPROVED", readData(approvedRes).path("status").asText());

        // 已核准後重複核准（舊版或終態）拒絕
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/leaves/" + leave1Id + "/approve")
                                .with(user(mgrA))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of("version", leave1Version))))
                        .andReturn(),
                200,
                ApiStatus.BUSINESS_ERROR);

        // 退回未填原因 -> 02
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/leaves/" + leave2Id + "/reject")
                                .with(user(mgrA))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of(
                                        "version", leave2Version, "reviewComment", "   "))))
                        .andReturn(),
                200,
                ApiStatus.VALIDATION_ERROR);

        // 退回有填原因 -> REJECTED
        MvcResult rejectedRes = mockMvc.perform(post("/api/leaves/" + leave2Id + "/reject")
                        .with(user(mgrA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "version", leave2Version, "reviewComment", "請先交接"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(rejectedRes, 200, ApiStatus.SUCCESS);
        assertEquals("REJECTED", readData(rejectedRes).path("status").asText());

        // 員工 A 撤回自己的第 3 筆 -> CANCELLED
        MvcResult cancelledRes = mockMvc.perform(post("/api/leaves/" + leave3Id + "/cancel")
                        .with(user(empA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("version", leave3Version))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(cancelledRes, 200, ApiStatus.SUCCESS);
        assertEquals("CANCELLED", readData(cancelledRes).path("status").asText());

        // 主管 A 嚴禁自簽本人假單 -> 403
        JsonNode mgrOwnLeave = readData(mockMvc.perform(post("/api/leaves")
                        .with(user(mgrA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", MON.toString(),
                                "startPeriod", "FULL",
                                "endDate", MON.toString(),
                                "endPeriod", "FULL",
                                "reason", "主管自請"))))
                .andReturn());
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/leaves/" + mgrOwnLeave.path("id").asLong() + "/approve")
                                .with(user(mgrA))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of(
                                        "version", mgrOwnLeave.path("version").asInt()))))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);

        // HR 可唯讀查詢全公司，不可簽核；IT_ADMIN 無權查全公司假單
        MvcResult hrList = mockMvc.perform(get("/api/hr/leaves").with(user(hr))).andReturn();
        ApiEnvelopeAssertions.assertEnvelope(hrList, 200, ApiStatus.SUCCESS);
        assertTrue(readData(hrList).path("total").asLong() >= 4L);

        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(post("/api/leaves/" + leave1Id + "/approve")
                                .with(user(hr))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON_MAPPER.writeValueAsString(Map.of("version", 0))))
                        .andReturn(),
                403,
                ApiStatus.FORBIDDEN);
        ApiEnvelopeAssertions.assertEnvelope(
                mockMvc.perform(get("/api/hr/leaves").with(user(itAdmin))).andReturn(),
                403,
                ApiStatus.FORBIDDEN);
    }
}
