package com.staffhub.auth;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.infra.ApiEnvelopeAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec-005 帳號開通、啟停、重設密碼與 RBAC 角色權限管理整合測試。
 *
 * <p>啟動真實隨機埠 Tomcat 並連線 {@code staffhub_test}，逐項驗證 AC-1 至 AC-7：
 * 401/403 鑑權、開通帳號與員工綁定、大小寫帳號規則、啟停／鎖定與重設密碼即時踢除 Session、
 * 防自停與防最後一位有效 {@code ADMIN} 鎖死、角色權限矩陣異動即時生效與樂觀鎖。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("Spec-005 系統帳號與 RBAC 權限管理整合測試")
class AdminUsersAndRbacIntegrationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private RoleMapper roleMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();
    private final List<Long> createdEmployeeIds = new ArrayList<>();
    private final List<Long> createdDepartmentIds = new ArrayList<>();
    private final List<String> touchedRolesToRestore = new ArrayList<>();

    @AfterEach
    void cleanUpTestData() {
        for (String roleCode : touchedRolesToRestore) {
            restoreDefaultRolePermissions(roleCode);
        }
        touchedRolesToRestore.clear();

        for (String username : createdUsernames) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?)",
                    username);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", username);
        }
        createdUsernames.clear();

        for (Long employeeId : createdEmployeeIds) {
            jdbcTemplate.update("DELETE FROM employees WHERE id = ?", employeeId);
        }
        createdEmployeeIds.clear();

        for (Long deptId : createdDepartmentIds) {
            jdbcTemplate.update("DELETE FROM departments WHERE id = ?", deptId);
        }
        createdDepartmentIds.clear();

        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    @Test
    @DisplayName("AC-1：未登入呼叫 /api/admin/** 回 401，非 system:admin 帳號呼叫回 403")
    void ac1_requiresAuthenticationAndSystemAdminPermission() throws Exception {
        // 未登入存取
        HttpResponse<String> unauthUsers = sendGet("/api/admin/users", null);
        ApiEnvelopeAssertions.assertEnvelope(unauthUsers, 401, ApiStatus.UNAUTHORIZED);

        HttpResponse<String> unauthRoles = sendGet("/api/admin/roles", null);
        ApiEnvelopeAssertions.assertEnvelope(unauthRoles, 401, ApiStatus.UNAUTHORIZED);

        // 非管理員（HR_STAFF / HR_MANAGER）登入後存取管理端點應回 403
        String hrPass = UUID.randomUUID().toString();
        UserRecord hrUser = createTestUser("hr_" + shortSuffix(), hrPass, UserStatus.ACTIVE, List.of("HR_MANAGER"));
        SessionContext hrSession = login(hrUser.getUsername(), hrPass);

        HttpResponse<String> forbiddenUsers = sendGet("/api/admin/users", hrSession);
        ApiEnvelopeAssertions.assertEnvelope(forbiddenUsers, 403, ApiStatus.FORBIDDEN);

        HttpResponse<String> forbiddenRoles = sendGet("/api/admin/roles", hrSession);
        ApiEnvelopeAssertions.assertEnvelope(forbiddenRoles, 403, ApiStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("AC-2：system:admin 開通帳號並綁定員工、無 passwordHash 外洩、拒絕大寫帳號與重複綁定")
    void ac2_createUserBindEmployeeAndValidateRules() throws Exception {
        String adminPass = UUID.randomUUID().toString();
        UserRecord admin = createTestUser("admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(admin.getUsername(), adminPass);

        Long deptId = insertTestDepartment("D" + shortSuffix(), "資訊處");
        Long empId = insertTestEmployee("EMP" + shortSuffix(), deptId, "測試新進員工");

        // 驗證未綁定員工選項可查詢到該員工
        HttpResponse<String> availEmpResp = sendGet("/api/admin/users/available-employees", adminSession);
        JsonNode availEmpBody = ApiEnvelopeAssertions.assertEnvelope(availEmpResp, 200, ApiStatus.SUCCESS);
        boolean foundInAvailable = false;
        for (JsonNode item : availEmpBody.path("data")) {
            if (item.path("id").asLong() == empId) {
                foundInAvailable = true;
                break;
            }
        }
        assertTrue(foundInAvailable);

        // 拒絕含大寫字元之開通帳號（回 02 驗證錯誤）
        String badPass = UUID.randomUUID().toString();
        HttpResponse<String> upperResp = sendJson(
                "POST",
                "/api/admin/users",
                Map.of("username", "UpperUser_" + shortSuffix(), "initialPassword", badPass, "roleCodes", List.of("EMPLOYEE")),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(upperResp, 200, ApiStatus.VALIDATION_ERROR);

        // 正常開通新帳號並綁定員工
        String newUsername = "new.user_" + shortSuffix();
        String newPass = UUID.randomUUID().toString();
        Map<String, Object> createPayload = new HashMap<>();
        createPayload.put("username", newUsername);
        createPayload.put("initialPassword", newPass);
        createPayload.put("roleCodes", List.of("EMPLOYEE", "MANAGER"));
        createPayload.put("employeeId", empId);

        HttpResponse<String> createResp = sendJson("POST", "/api/admin/users", createPayload, adminSession);
        assertFalse(createResp.body().contains("passwordHash"));
        JsonNode createdData = ApiEnvelopeAssertions.assertEnvelope(createResp, 200, ApiStatus.SUCCESS).path("data");
        long createdUserId = createdData.path("id").asLong();
        createdUserIds.add(createdUserId);
        createdUsernames.add(newUsername);

        assertEquals(newUsername, createdData.path("username").asText());
        assertEquals("ACTIVE", createdData.path("status").asText());
        assertEquals(empId.longValue(), createdData.path("employee").path("id").asLong());
        assertTrue(createdData.path("roles").toString().contains("MANAGER"));
        assertTrue(createdData.path("permissions").toString().contains(PermissionCodes.EMPLOYEE_DEPT));

        // 新帳號以大寫輸入登入時，後端自動轉小寫登入成功且 /api/auth/me 權限正確
        SessionContext newUserSession = login(newUsername.toUpperCase(Locale.ROOT), newPass);
        HttpResponse<String> meResp = sendGet("/api/auth/me", newUserSession);
        JsonNode meData = ApiEnvelopeAssertions.assertEnvelope(meResp, 200, ApiStatus.SUCCESS).path("data");
        assertEquals(newUsername, meData.path("username").asText());
        assertTrue(meData.path("permissions").toString().contains(PermissionCodes.EMPLOYEE_DEPT));

        // 查詢清單無 passwordHash 且可依關鍵字篩選
        HttpResponse<String> listResp =
                sendGet("/api/admin/users?keyword=" + newUsername + "&status=ACTIVE&roleCode=MANAGER", adminSession);
        assertFalse(listResp.body().contains("passwordHash"));
        JsonNode listData = ApiEnvelopeAssertions.assertEnvelope(listResp, 200, ApiStatus.SUCCESS).path("data");
        assertEquals(1, listData.path("total").asLong());

        // 重複 username 回 03
        HttpResponse<String> dupUserResp = sendJson(
                "POST",
                "/api/admin/users",
                Map.of("username", newUsername, "initialPassword", UUID.randomUUID().toString(), "roleCodes", List.of("EMPLOYEE")),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(dupUserResp, 200, ApiStatus.BUSINESS_ERROR);

        // 重複綁定同一員工回 03
        Map<String, Object> dupBindPayload = new HashMap<>();
        dupBindPayload.put("username", "another_" + shortSuffix());
        dupBindPayload.put("initialPassword", UUID.randomUUID().toString());
        dupBindPayload.put("roleCodes", List.of("EMPLOYEE"));
        dupBindPayload.put("employeeId", empId);
        HttpResponse<String> dupBindResp = sendJson("POST", "/api/admin/users", dupBindPayload, adminSession);
        ApiEnvelopeAssertions.assertEnvelope(dupBindResp, 200, ApiStatus.BUSINESS_ERROR);
    }

    @Test
    @DisplayName("AC-3：管理員停用與鎖定帳號後立即踢除活躍 Session 且拒絕重新登入，重新啟用後恢復")
    void ac3_disableAndLockInvalidatesActiveSessionImmediately() throws Exception {
        String adminPass = UUID.randomUUID().toString();
        UserRecord admin = createTestUser("admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(admin.getUsername(), adminPass);

        String targetPass = UUID.randomUUID().toString();
        UserRecord target = createTestUser("emp_" + shortSuffix(), targetPass, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        SessionContext targetSession = login(target.getUsername(), targetPass);

        // 先確認目標帳號原 Session 有效
        assertEquals(200, sendGet("/api/auth/me", targetSession).statusCode());

        // 停用目標帳號
        HttpResponse<String> disableResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/status",
                Map.of("status", "DISABLED", "version", 0),
                adminSession);
        JsonNode disabledData = ApiEnvelopeAssertions.assertEnvelope(disableResp, 200, ApiStatus.SUCCESS).path("data");
        assertEquals("DISABLED", disabledData.path("status").asText());
        long nextVersion = disabledData.path("version").asLong();

        // 原 Session 立即失效（401）且重新登入失敗（03）
        assertEquals(401, sendGet("/api/auth/me", targetSession).statusCode());
        HttpResponse<String> reloginDisabled = attemptLogin(target.getUsername(), targetPass);
        ApiEnvelopeAssertions.assertEnvelope(reloginDisabled, 200, ApiStatus.BUSINESS_ERROR);

        // 重新啟用後可再次登入，再測試 LOCKED 立即踢除
        HttpResponse<String> reactivateResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/status",
                Map.of("status", "ACTIVE", "version", nextVersion),
                adminSession);
        long activeVersion = ApiEnvelopeAssertions.assertEnvelope(reactivateResp, 200, ApiStatus.SUCCESS)
                .path("data")
                .path("version")
                .asLong();

        SessionContext targetSession2 = login(target.getUsername(), targetPass);
        assertEquals(200, sendGet("/api/auth/me", targetSession2).statusCode());

        HttpResponse<String> lockResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/status",
                Map.of("status", "LOCKED", "version", activeVersion),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(lockResp, 200, ApiStatus.SUCCESS);
        assertEquals(401, sendGet("/api/auth/me", targetSession2).statusCode());
    }

    @Test
    @DisplayName("AC-4：重設密碼後立即踢除舊 Session，舊密碼無法登入、新密碼可正常登入")
    void ac4_resetPasswordInvalidatesSessionAndUpdatesCredential() throws Exception {
        String adminPass = UUID.randomUUID().toString();
        UserRecord admin = createTestUser("admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(admin.getUsername(), adminPass);

        String oldPass = UUID.randomUUID().toString();
        String newPass = UUID.randomUUID() + "a1";
        UserRecord target = createTestUser("pwd_" + shortSuffix(), oldPass, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        SessionContext targetSession = login(target.getUsername(), oldPass);

        // 弱密碼（僅數字或僅英文字母）應遭 @Pattern 拒絕
        HttpResponse<String> digitsOnlyResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/password",
                Map.of("newPassword", "12345678", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(digitsOnlyResp, 200, ApiStatus.VALIDATION_ERROR);

        HttpResponse<String> lettersOnlyResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/password",
                Map.of("newPassword", "abcdefgh", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(lettersOnlyResp, 200, ApiStatus.VALIDATION_ERROR);

        HttpResponse<String> resetResp = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/password",
                Map.of("newPassword", newPass, "version", 0),
                adminSession);
        assertFalse(resetResp.body().contains("passwordHash"));
        ApiEnvelopeAssertions.assertEnvelope(resetResp, 200, ApiStatus.SUCCESS);

        // 原 Session 立即失效
        assertEquals(401, sendGet("/api/auth/me", targetSession).statusCode());

        // 舊密碼登入失敗，新密碼登入成功
        HttpResponse<String> oldLogin = attemptLogin(target.getUsername(), oldPass);
        ApiEnvelopeAssertions.assertEnvelope(oldLogin, 200, ApiStatus.BUSINESS_ERROR);

        SessionContext newSession = login(target.getUsername(), newPass);
        assertEquals(200, sendGet("/api/auth/me", newSession).statusCode());
    }

    @Test
    @DisplayName("AC-5：禁止自停、禁止停用／拔除最後一位有效 IT_ADMIN、禁止移除 IT_ADMIN 的 system:admin 權限")
    void ac5_preventSelfDisableAndLastAdminLockout() throws Exception {
        // 確保測試執行期間僅有 1 位有效 IT_ADMIN
        String adminPass = UUID.randomUUID().toString();
        UserRecord soloAdmin = createTestUser("solo_admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(soloAdmin.getUsername(), adminPass);

        // 1. 禁止停用／鎖定自身
        HttpResponse<String> selfDisable = sendJson(
                "PATCH",
                "/api/admin/users/" + soloAdmin.getId() + "/status",
                Map.of("status", "DISABLED", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(selfDisable, 200, ApiStatus.BUSINESS_ERROR);

        HttpResponse<String> selfLock = sendJson(
                "PATCH",
                "/api/admin/users/" + soloAdmin.getId() + "/status",
                Map.of("status", "LOCKED", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(selfLock, 200, ApiStatus.BUSINESS_ERROR);

        // 2. 明確斷言目前測試庫僅存 1 位有效 IT_ADMIN，拔除其 IT_ADMIN 角色必回 03（避免條件式靜默略過）
        long activeAdmins = userMapper.countActiveUsersByRoleCode("IT_ADMIN");
        assertEquals(1L, activeAdmins, "測試庫於 AC-5 執行時應僅有 1 位有效 IT_ADMIN");
        HttpResponse<String> stripLastAdmin = sendJson(
                "PUT",
                "/api/admin/users/" + soloAdmin.getId() + "/roles",
                Map.of("roleCodes", List.of("HR_STAFF"), "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(stripLastAdmin, 200, ApiStatus.BUSINESS_ERROR);

        // 3. 禁止移除 IT_ADMIN 角色之 system:admin 權限碼
        Long adminRoleId = roleMapper.findIdByCode("IT_ADMIN").orElseThrow();
        HttpResponse<String> stripSystemAdmin = sendJson(
                "PUT",
                "/api/admin/roles/" + adminRoleId + "/permissions",
                Map.of("permissionCodes", List.of(PermissionCodes.EMPLOYEE_SELF)),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(stripSystemAdmin, 200, ApiStatus.BUSINESS_ERROR);
    }

    @Test
    @DisplayName("AC-6：更新角色權限矩陣立即踢除持有該角色之活躍 Session，重新登入反映最新權限")
    void ac6_updateRolePermissionsInvalidatesSessionsAndReflectsOnRelogin() throws Exception {
        String adminPass = UUID.randomUUID().toString();
        UserRecord admin = createTestUser("admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(admin.getUsername(), adminPass);

        String managerPass = UUID.randomUUID().toString();
        UserRecord manager = createTestUser("mgr_" + shortSuffix(), managerPass, UserStatus.ACTIVE, List.of("MANAGER"));
        SessionContext managerSession = login(manager.getUsername(), managerPass);

        // 更新前確認 MANAGER 尚未擁有 department:manage
        JsonNode beforeMe = ApiEnvelopeAssertions.assertEnvelope(
                        sendGet("/api/auth/me", managerSession), 200, ApiStatus.SUCCESS)
                .path("data");
        assertFalse(beforeMe.path("permissions").toString().contains(PermissionCodes.DEPARTMENT_MANAGE));

        // 記錄以便 @AfterEach 復原 MANAGER 權限
        touchedRolesToRestore.add("MANAGER");
        Long managerRoleId = roleMapper.findIdByCode("MANAGER").orElseThrow();

        HttpResponse<String> updateResp = sendJson(
                "PUT",
                "/api/admin/roles/" + managerRoleId + "/permissions",
                Map.of(
                        "permissionCodes",
                        List.of(
                                PermissionCodes.EMPLOYEE_SELF,
                                PermissionCodes.EMPLOYEE_DEPT,
                                PermissionCodes.DEPARTMENT_MANAGE)),
                adminSession);
        JsonNode updatedRole = ApiEnvelopeAssertions.assertEnvelope(updateResp, 200, ApiStatus.SUCCESS).path("data");
        assertTrue(updatedRole.path("permissionCodes").toString().contains(PermissionCodes.DEPARTMENT_MANAGE));

        // 持有 MANAGER 角色之活躍 Session 立即失效
        assertEquals(401, sendGet("/api/auth/me", managerSession).statusCode());

        // 重新登入後權限碼清單反映最新設定
        SessionContext refreshedSession = login(manager.getUsername(), managerPass);
        JsonNode afterMe = ApiEnvelopeAssertions.assertEnvelope(
                        sendGet("/api/auth/me", refreshedSession), 200, ApiStatus.SUCCESS)
                .path("data");
        assertTrue(afterMe.path("permissions").toString().contains(PermissionCodes.DEPARTMENT_MANAGE));
    }

    @Test
    @DisplayName("AC-7：版本號過期時，狀態變更、角色指派與重設密碼皆因樂觀鎖衝突回 03")
    void ac7_optimisticLockRejectsStaleVersion() throws Exception {
        String adminPass = UUID.randomUUID().toString();
        UserRecord admin = createTestUser("admin_" + shortSuffix(), adminPass, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        SessionContext adminSession = login(admin.getUsername(), adminPass);

        String targetPass = UUID.randomUUID().toString();
        UserRecord target = createTestUser("opt_" + shortSuffix(), targetPass, UserStatus.ACTIVE, List.of("EMPLOYEE"));

        // 先正常更新角色讓 version 從 0 變為 1
        HttpResponse<String> firstRoleUpdate = sendJson(
                "PUT",
                "/api/admin/users/" + target.getId() + "/roles",
                Map.of("roleCodes", List.of("EMPLOYEE", "MANAGER"), "version", 0),
                adminSession);
        long latestVersion = ApiEnvelopeAssertions.assertEnvelope(firstRoleUpdate, 200, ApiStatus.SUCCESS)
                .path("data")
                .path("version")
                .asLong();
        assertEquals(1L, latestVersion);

        // 以過期的 version=0 嘗試狀態變更、角色指派、重設密碼，皆應回 03
        HttpResponse<String> staleStatus = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/status",
                Map.of("status", "DISABLED", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(staleStatus, 200, ApiStatus.BUSINESS_ERROR);

        HttpResponse<String> staleRoles = sendJson(
                "PUT",
                "/api/admin/users/" + target.getId() + "/roles",
                Map.of("roleCodes", List.of("EMPLOYEE"), "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(staleRoles, 200, ApiStatus.BUSINESS_ERROR);

        HttpResponse<String> stalePassword = sendJson(
                "PATCH",
                "/api/admin/users/" + target.getId() + "/password",
                Map.of("newPassword", UUID.randomUUID() + "a1", "version", 0),
                adminSession);
        ApiEnvelopeAssertions.assertEnvelope(stalePassword, 200, ApiStatus.BUSINESS_ERROR);
    }

    private UserRecord createTestUser(String username, String rawPassword, UserStatus status, List<String> roleCodes) {
        UserRecord user = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .status(status)
                .build();
        userMapper.insertUser(user);
        createdUserIds.add(user.getId());
        createdUsernames.add(username);
        for (String roleCode : roleCodes) {
            Long roleId = roleMapper.findIdByCode(roleCode).orElseThrow();
            userMapper.insertUserRole(user.getId(), roleId);
        }
        return user;
    }

    private Long insertTestDepartment(String code, String name) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO departments (code, name, unit_type, status) VALUES (?, ?, 'COMPANY', 'ACTIVE') RETURNING id",
                Long.class,
                code,
                name);
        createdDepartmentIds.add(id);
        return id;
    }

    private Long insertTestEmployee(String employeeNo, Long departmentId, String fullName) {
        String email = employeeNo.toLowerCase(Locale.ROOT) + "@staffhub.local";
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO employees (employee_no, department_id, full_name, email, job_title, employment_status, hire_date) VALUES (?, ?, ?, ?, '工程師', 'ACTIVE', CURRENT_DATE) RETURNING id",
                Long.class,
                employeeNo,
                departmentId,
                fullName,
                email);
        createdEmployeeIds.add(id);
        return id;
    }

    private void restoreDefaultRolePermissions(String roleCode) {
        Long roleId = roleMapper.findIdByCode(roleCode).orElse(null);
        if (roleId == null) {
            return;
        }
        jdbcTemplate.update("DELETE FROM role_permissions WHERE role_id = ?", roleId);
        List<String> defaults = switch (roleCode) {
            case "EMPLOYEE" -> List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.LEAVE_SELF);
            case "MANAGER" -> List.of(
                    PermissionCodes.EMPLOYEE_SELF,
                    PermissionCodes.EMPLOYEE_DEPT,
                    PermissionCodes.LEAVE_SELF,
                    PermissionCodes.LEAVE_APPROVE);
            case "HR_STAFF" -> List.of(
                    PermissionCodes.EMPLOYEE_SELF,
                    PermissionCodes.EMPLOYEE_READ,
                    PermissionCodes.EMPLOYEE_WRITE,
                    PermissionCodes.DEPARTMENT_READ,
                    PermissionCodes.LEAVE_SELF,
                    PermissionCodes.LEAVE_READ);
            case "HR_MANAGER" -> List.of(
                    PermissionCodes.EMPLOYEE_SELF,
                    PermissionCodes.EMPLOYEE_READ,
                    PermissionCodes.EMPLOYEE_WRITE,
                    PermissionCodes.DEPARTMENT_READ,
                    PermissionCodes.DEPARTMENT_MANAGE,
                    PermissionCodes.LEAVE_SELF,
                    PermissionCodes.LEAVE_READ);
            case "IT_ADMIN" -> List.of(
                    PermissionCodes.EMPLOYEE_SELF,
                    PermissionCodes.SYSTEM_ADMIN,
                    PermissionCodes.AUDIT_READ,
                    PermissionCodes.LEAVE_SELF);
            default -> List.of();
        };
        for (String permCode : defaults) {
            Long permId = jdbcTemplate.queryForObject(
                    "SELECT id FROM permissions WHERE code = ?", Long.class, permCode);
            if (permId != null) {
                jdbcTemplate.update(
                        "INSERT INTO role_permissions (role_id, permission_id) VALUES (?, ?)", roleId, permId);
            }
        }
    }

    private SessionContext login(String username, String password) throws Exception {
        SessionContext ctx = fetchCsrfContext(null);
        HttpResponse<String> loginResp =
                sendJson("POST", "/api/auth/login", Map.of("username", username, "password", password), ctx);
        ApiEnvelopeAssertions.assertEnvelope(loginResp, 200, ApiStatus.SUCCESS);
        SessionContext loggedIn = ctx.mergeFrom(loginResp);
        // 登入成功後重新取得最新 CSRF Token（避免登入輪換 Session 後舊 Token 失效）
        return fetchCsrfContext(loggedIn);
    }

    private HttpResponse<String> attemptLogin(String username, String password) throws Exception {
        SessionContext ctx = fetchCsrfContext(null);
        return sendJson("POST", "/api/auth/login", Map.of("username", username, "password", password), ctx);
    }

    private SessionContext fetchCsrfContext(SessionContext existing) throws Exception {
        HttpResponse<String> resp = sendGet("/api/auth/csrf", existing);
        assertEquals(200, resp.statusCode());
        SessionContext merged = (existing == null ? new SessionContext(new HashMap<>()) : existing).mergeFrom(resp);
        String csrfToken = merged.cookies().get("XSRF-TOKEN");
        assertNotNull(csrfToken, "XSRF-TOKEN cookie must be set by /api/auth/csrf");
        return merged.withCsrfToken(csrfToken);
    }

    private HttpResponse<String> sendGet(String path, SessionContext ctx) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET();
        if (ctx != null && !ctx.cookies().isEmpty()) {
            builder.header("Cookie", ctx.cookieHeader());
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> sendJson(String method, String path, Object payload, SessionContext ctx)
            throws Exception {
        String body = objectMapper.writeValueAsString(payload);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (ctx != null) {
            if (!ctx.cookies().isEmpty()) {
                builder.header("Cookie", ctx.cookieHeader());
            }
            if (ctx.csrfToken() != null) {
                builder.header("X-XSRF-TOKEN", ctx.csrfToken());
            }
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String shortSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private record SessionContext(Map<String, String> cookies, String csrfToken) {

        private SessionContext(Map<String, String> cookies) {
            this(cookies, null);
        }

        private SessionContext withCsrfToken(String token) {
            return new SessionContext(new HashMap<>(cookies), token);
        }

        private SessionContext mergeFrom(HttpResponse<?> response) {
            Map<String, String> next = new HashMap<>(cookies);
            for (String setCookie : response.headers().allValues("Set-Cookie")) {
                String pair = setCookie.split(";", 2)[0];
                int idx = pair.indexOf('=');
                if (idx > 0) {
                    String name = pair.substring(0, idx).trim();
                    String value = pair.substring(idx + 1).trim();
                    if (value.isEmpty()) {
                        next.remove(name);
                    } else {
                        next.put(name, value);
                    }
                }
            }
            return new SessionContext(next, csrfToken);
        }

        private String cookieHeader() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> entry : cookies.entrySet()) {
                if (!sb.isEmpty()) {
                    sb.append("; ");
                }
                sb.append(entry.getKey()).append('=').append(entry.getValue());
            }
            return sb.toString();
        }
    }
}
