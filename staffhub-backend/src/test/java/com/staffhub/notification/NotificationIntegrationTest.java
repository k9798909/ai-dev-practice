package com.staffhub.notification;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.infra.ApiEnvelopeAssertions;
import com.staffhub.notification.adapter.SseNotificationPushAdapter;
import com.staffhub.notification.dto.NotificationResponse;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec-011 站內通知層整合測試（連線真實 {@code staffhub_test} PostgreSQL 資料庫，驗證 AC-1 ～ AC-8）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Spec-011 站內通知層整合測試")
class NotificationIntegrationTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private static final LocalDate MON = LocalDate.of(2026, 12, 21);
    private static final LocalDate TUE = LocalDate.of(2026, 12, 22);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private SseNotificationPushAdapter notificationPushPort;

    private Long hqId;
    private Long divAId;
    private Long teamAId;

    private Long hqMgrUserId;
    private Long mgrA1UserId;
    private Long mgrA2UserId;
    private Long empAUserId;
    private Long empOtherUserId;

    @BeforeEach
    void setupFixtures() {
        cleanup();
        reset(notificationPushPort);

        hqId = insertDept("NF_IT_HQ", "測試總部", "COMPANY", null);
        divAId = insertDept("NF_IT_DIVA", "測試A處", "DIVISION", hqId);
        teamAId = insertDept("NF_IT_TEAMA", "測試A組", "TEAM", divAId);

        hqMgrUserId = insertUser("nf_it_hq_mgr");
        Long hqMgrEmpId = insertEmployee("NF_H001", hqMgrUserId, hqId, "總經理", "nf_h001@test.local");
        insertManager(hqId, hqMgrEmpId, "PRIMARY");

        mgrA1UserId = insertUser("nf_it_mgr_a1");
        Long mgrA1EmpId = insertEmployee("NF_M001", mgrA1UserId, divAId, "A處主管1", "nf_m001@test.local");
        insertManager(divAId, mgrA1EmpId, "PRIMARY");

        mgrA2UserId = insertUser("nf_it_mgr_a2");
        Long mgrA2EmpId = insertEmployee("NF_M002", mgrA2UserId, divAId, "A處主管2", "nf_m002@test.local");
        insertManager(divAId, mgrA2EmpId, "DEPUTY");

        empAUserId = insertUser("nf_it_emp_a");
        insertEmployee("NF_E001", empAUserId, teamAId, "員工A", "nf_e001@test.local");

        empOtherUserId = insertUser("nf_it_emp_other");
        insertEmployee("NF_E002", empOtherUserId, teamAId, "員工B", "nf_e002@test.local");
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    @Test
    @DisplayName("AC-6：未登入存取所有 /api/notifications/** 端點（含 /stream）應回傳 401")
    void shouldRejectUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/api/notifications/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/notifications/1/read").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/notifications/read-all").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/stream")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("AC-1 / AC-2 / AC-4 / AC-5：送審遞補通知、SSE 推播、核准自動結案同步與結果通知")
    void shouldNotifyFallbackApproveResolveAndPushSse() throws Exception {
        // teamA 無主管，應遞補通知 divA 的兩位主管，且不通知 HQ 主管
        Long leaveId = createLeave(empAUserId, MON, TUE, "特休申請");

        // 確認 DB 寫入兩筆 ACTION 通知給 divA 主管
        assertEquals(2, countNotificationsBySource("LEAVE_REQUEST", leaveId));
        assertEquals(0, countNotificationsForUser(hqMgrUserId));

        // AC-2：AFTER_COMMIT 應推送 notification 事件給兩位主管，不推給 HQ 主管
        verify(notificationPushPort, times(1)).pushNotification(eq(mgrA1UserId), any(NotificationResponse.class));
        verify(notificationPushPort, times(1)).pushNotification(eq(mgrA2UserId), any(NotificationResponse.class));
        verify(notificationPushPort, never()).pushNotification(eq(hqMgrUserId), any(NotificationResponse.class));

        // 主管1 查詢 summary 應有 1 筆未讀待辦
        JsonNode summaryBefore = fetchSummary(mgrA1UserId);
        assertEquals(1, summaryBefore.path("unreadCount").asLong());
        assertEquals(1, summaryBefore.path("pendingActionCount").asLong());
        assertEquals(0, summaryBefore.path("unreadInfoCount").asLong());

        // 主管1 核准請假單
        approveLeave(mgrA1UserId, leaveId, 0);

        // AC-4：兩位主管的 ACTION 通知皆自動結案並標記已讀，且推播 sync 事件
        Integer unresolvedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM notifications WHERE source_type = 'LEAVE_REQUEST' AND source_id = ? AND level = 'ACTION' AND (resolved_at IS NULL OR read_at IS NULL)",
                Integer.class,
                leaveId);
        assertEquals(0, unresolvedCount);
        verify(notificationPushPort, times(1)).pushSync(eq(mgrA1UserId));
        verify(notificationPushPort, times(1)).pushSync(eq(mgrA2UserId));

        // 主管2 的 summary 未讀數即時歸零
        JsonNode mgrA2Summary = fetchSummary(mgrA2UserId);
        assertEquals(0, mgrA2Summary.path("unreadCount").asLong());
        assertEquals(0, mgrA2Summary.path("pendingActionCount").asLong());

        // AC-5：申請人收到 INFO 核准通知，且可導向 /leaves/{id}
        JsonNode empSummary = fetchSummary(empAUserId);
        assertEquals(1, empSummary.path("unreadCount").asLong());
        assertEquals(0, empSummary.path("pendingActionCount").asLong());
        assertEquals(1, empSummary.path("unreadInfoCount").asLong());
        JsonNode recentItem = empSummary.path("recentItems").get(0);
        assertEquals("請假單已核准", recentItem.path("title").asString());
        assertEquals("/leaves/" + leaveId, recentItem.path("targetRoute").asString());
        verify(notificationPushPort, times(1)).pushNotification(eq(empAUserId), any(NotificationResponse.class));
    }

    @Test
    @DisplayName("AC-4：員工撤回請假單應自動結案主管 ACTION 通知並推播 sync")
    void shouldResolveActionsWhenCancelled() throws Exception {
        Long leaveId = createLeave(empAUserId, MON, MON, "事假申請");
        assertEquals(1, fetchSummary(mgrA1UserId).path("pendingActionCount").asLong());

        cancelLeave(empAUserId, leaveId, 0);

        assertEquals(0, fetchSummary(mgrA1UserId).path("pendingActionCount").asLong());
        assertEquals(0, fetchSummary(mgrA2UserId).path("pendingActionCount").asLong());
        verify(notificationPushPort, times(1)).pushSync(eq(mgrA1UserId));
        verify(notificationPushPort, times(1)).pushSync(eq(mgrA2UserId));
    }

    @Test
    @DisplayName("AC-5 / AC-7：單筆已讀、全部已讀與防 IDOR（標記他人通知回 404）")
    void shouldEnforceIdorAndMarkRead() throws Exception {
        Long leaveId = createLeave(empAUserId, MON, MON, "特休測試");
        Long mgrNotificationId = jdbcTemplate.queryForObject(
                "SELECT id FROM notifications WHERE recipient_user_id = ? AND source_id = ? LIMIT 1",
                Long.class,
                mgrA1UserId,
                leaveId);
        assertNotNull(mgrNotificationId);

        // AC-7：empOther 試圖標記主管通知已讀 → ADR-003 查無資料信封 (status="01") 且 DB 不變
        MvcResult idorResult = mockMvc.perform(patch("/api/notifications/{id}/read", mgrNotificationId)
                        .with(csrf())
                        .with(user(principalOf(empOtherUserId, "nf_it_emp_other", List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(idorResult, 200, ApiStatus.NOT_FOUND);
        assertEquals(1, fetchSummary(mgrA1UserId).path("unreadCount").asLong());

        // 本人單筆標記已讀 → 成功且未讀歸零
        MvcResult readResult = mockMvc.perform(patch("/api/notifications/{id}/read", mgrNotificationId)
                        .with(csrf())
                        .with(user(principalOf(mgrA1UserId, "nf_it_mgr_a1", List.of(PermissionCodes.LEAVE_APPROVE)))))
                .andReturn();
        JsonNode readData = ApiEnvelopeAssertions.assertEnvelope(readResult, 200, ApiStatus.SUCCESS).path("data");
        assertEquals(true, readData.path("read").asBoolean());
        assertEquals(0, fetchSummary(mgrA1UserId).path("unreadCount").asLong());

        // 主管2 全部標記已讀
        MvcResult readAllResult = mockMvc.perform(patch("/api/notifications/read-all")
                        .with(csrf())
                        .with(user(principalOf(mgrA2UserId, "nf_it_mgr_a2", List.of(PermissionCodes.LEAVE_APPROVE)))))
                .andReturn();
        JsonNode readAllData = ApiEnvelopeAssertions.assertEnvelope(readAllResult, 200, ApiStatus.SUCCESS).path("data");
        assertEquals(1, readAllData.path("updatedCount").asInt());
        assertEquals(0, fetchSummary(mgrA2UserId).path("unreadCount").asLong());
    }

    @Test
    @DisplayName("AC-8：送審業務檢核失敗（日期重疊）rollback 時不得寫入通知也不得推播 SSE")
    void shouldNotWriteOrPushNotificationOnRollback() throws Exception {
        createLeave(empAUserId, MON, TUE, "第一張假單");
        reset(notificationPushPort);
        int beforeCount = countAllTestNotifications();

        MvcResult overlapResult = mockMvc.perform(post("/api/leaves")
                        .with(csrf())
                        .with(user(principalOf(empAUserId, "nf_it_emp_a", List.of(PermissionCodes.LEAVE_SELF))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", MON.toString(),
                                "startPeriod", "FULL",
                                "endDate", MON.toString(),
                                "endPeriod", "FULL",
                                "reason", "重疊假單"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(overlapResult, 200, ApiStatus.BUSINESS_ERROR);

        assertEquals(beforeCount, countAllTestNotifications());
        verify(notificationPushPort, never()).pushNotification(any(), any());
    }

    private Long createLeave(Long userId, LocalDate start, LocalDate end, String reason) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/leaves")
                        .with(csrf())
                        .with(user(principalOf(userId, "user_" + userId, List.of(PermissionCodes.LEAVE_SELF))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", start.toString(),
                                "startPeriod", "FULL",
                                "endDate", end.toString(),
                                "endPeriod", "FULL",
                                "reason", reason))))
                .andReturn();
        return ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS).path("data").path("id").asLong();
    }

    private void approveLeave(Long managerUserId, Long leaveId, int version) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/leaves/{id}/approve", leaveId)
                        .with(csrf())
                        .with(user(principalOf(managerUserId, "mgr_" + managerUserId, List.of(PermissionCodes.LEAVE_APPROVE))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("version", version, "reviewComment", "同意"))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
    }

    private void cancelLeave(Long employeeUserId, Long leaveId, int version) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/leaves/{id}/cancel", leaveId)
                        .with(csrf())
                        .with(user(principalOf(employeeUserId, "emp_" + employeeUserId, List.of(PermissionCodes.LEAVE_SELF))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON_MAPPER.writeValueAsString(Map.of("version", version))))
                .andReturn();
        ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
    }

    private JsonNode fetchSummary(Long userId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/notifications/summary")
                        .with(user(principalOf(userId, "user_" + userId, List.of(PermissionCodes.EMPLOYEE_SELF)))))
                .andReturn();
        return ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS).path("data");
    }

    private int countNotificationsBySource(String sourceType, Long sourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM notifications WHERE source_type = ? AND source_id = ?",
                Integer.class,
                sourceType,
                sourceId);
        return count == null ? 0 : count;
    }

    private int countNotificationsForUser(Long userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM notifications WHERE recipient_user_id = ?", Integer.class, userId);
        return count == null ? 0 : count;
    }

    private int countAllTestNotifications() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM notifications WHERE recipient_user_id IN (?, ?, ?, ?, ?)",
                Integer.class,
                hqMgrUserId,
                mgrA1UserId,
                mgrA2UserId,
                empAUserId,
                empOtherUserId);
        return count == null ? 0 : count;
    }

    private static StaffHubUserPrincipal principalOf(Long userId, String username, List<String> authorities) {
        return new StaffHubUserPrincipal(userId, username, "N/A", UserStatus.ACTIVE, List.of(), authorities);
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
                "INSERT INTO users (username, password_hash, status) VALUES (?, '$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyha', 'ACTIVE') RETURNING id",
                Long.class,
                username);
    }

    private Long insertEmployee(String empNo, Long userId, Long deptId, String fullName, String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO employees (employee_no, user_id, department_id, full_name, email, job_title, employment_status, hire_date) VALUES (?, ?, ?, ?, ?, '工程師', 'ACTIVE', '2025-01-01') RETURNING id",
                Long.class,
                empNo,
                userId,
                deptId,
                fullName,
                email);
    }

    private void insertManager(Long deptId, Long employeeId, String managerType) {
        jdbcTemplate.update(
                "INSERT INTO department_managers (department_id, employee_id, manager_type) VALUES (?, ?, ?)",
                deptId,
                employeeId,
                managerType);
    }

    private void cleanup() {
        jdbcTemplate.update("DELETE FROM notifications WHERE recipient_user_id IN (SELECT id FROM users WHERE username LIKE 'nf_it_%')");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE target_type = 'LEAVE_REQUEST' AND target_id IN (SELECT CAST(id AS VARCHAR) FROM leave_requests WHERE department_id IN (SELECT id FROM departments WHERE code LIKE 'NF_IT_%'))");
        jdbcTemplate.update("DELETE FROM leave_requests WHERE department_id IN (SELECT id FROM departments WHERE code LIKE 'NF_IT_%')");
        jdbcTemplate.update("DELETE FROM department_managers WHERE department_id IN (SELECT id FROM departments WHERE code LIKE 'NF_IT_%')");
        jdbcTemplate.update("DELETE FROM employees WHERE employee_no LIKE 'NF_%'");
        jdbcTemplate.update("DELETE FROM users WHERE username LIKE 'nf_it_%'");
        jdbcTemplate.update("DELETE FROM departments WHERE code LIKE 'NF_IT_%'");
    }
}
