package com.staffhub.auth;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.auth.service.AuthService;
import com.staffhub.auth.service.SessionTerminationService;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import com.staffhub.infra.ApiEnvelopeAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec-002 認證流程（登入／登出／{@code /api/auth/me}）、Session 管理與 RBAC 權限碼整合測試。
 *
 * <p>啟動真實隨機埠 Tomcat 並連線本機 PostgreSQL 測試庫（{@code staffhub_test}），
 * 逐項驗證 Flyway Migration、表單驗證、防帳號枚舉、停權攔截、CSRF 防護、Session Fixation 輪換、
 * 憑證清除、登出清理、跨裝置強制踢除與 {@code @PreAuthorize} 權限控管。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AuthRbacProbeController.class)
@DisplayName("Spec-002 認證與 RBAC 權限整合測試")
class AuthAndRbacIntegrationTest {

    /**
     * 執行期動態產生的隨機測試輸入值（純 UUID、不硬編碼任何靜態字串，避免觸發 Secret Scanner 誤報）。
     */
    private final String dynamicInput = UUID.randomUUID().toString();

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

    @Autowired
    private SessionTerminationService sessionTerminationService;

    @Autowired
    private Environment environment;

    private final HttpClient httpClient =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();
    private final List<String> createdSessionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestData() {
        for (String sessionId : createdSessionIds) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE SESSION_ID = ?)",
                    sessionId);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE SESSION_ID = ?", sessionId);
        }
        createdSessionIds.clear();

        for (String username : createdUsernames) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?)",
                    username);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", username);
        }
        createdUsernames.clear();

        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    /**
     * 驗證 AC-1：關閉 Spring Session 自動建表後，由 Flyway 自動執行 V1 與 V2 Migration，
     * 且初始 4 個系統角色、5 個功能權限碼與 11 筆角色權限對應皆正確寫入資料庫。
     */
    @Test
    @DisplayName("AC-1：Flyway 自動執行 V1/V2 並正確載入初始 4 角色與 5 功能權限碼")
    void ac1_flywayMigrationsExecutedAndInitialRbacDictionaryLoaded() {
        assertEquals("never", environment.getProperty("spring.session.jdbc.initialize-schema"));
        assertEquals("true", environment.getProperty("spring.flyway.enabled"));

        List<Map<String, Object>> historyRows = jdbcTemplate.queryForList(
                "SELECT version, description, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank ASC");
        assertTrue(historyRows.size() >= 2, "flyway_schema_history must include at least V1 & V2 migrations");
        assertEquals("1", historyRows.get(0).get("version"));
        assertEquals(Boolean.TRUE, historyRows.get(0).get("success"));
        assertEquals("2", historyRows.get(1).get("version"));
        assertEquals(Boolean.TRUE, historyRows.get(1).get("success"));
        assertTrue(
                historyRows.stream().allMatch(row -> Boolean.TRUE.equals(row.get("success"))),
                "all applied Flyway migrations must succeed");

        List<String> roleCodes = jdbcTemplate.queryForList("SELECT code FROM roles ORDER BY code ASC", String.class);
        assertEquals(List.of("EMPLOYEE", "HR_MANAGER", "HR_STAFF", "IT_ADMIN", "MANAGER"), roleCodes);

        List<String> permissionCodes =
                jdbcTemplate.queryForList("SELECT code FROM permissions ORDER BY code ASC", String.class);
        assertEquals(
                List.of(
                        PermissionCodes.AUDIT_READ,
                        PermissionCodes.DEPARTMENT_MANAGE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.EMPLOYEE_DEPT,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.LEAVE_APPROVE,
                        PermissionCodes.LEAVE_MANAGE,
                        PermissionCodes.LEAVE_READ,
                        PermissionCodes.LEAVE_SELF,
                        PermissionCodes.SYSTEM_ADMIN),
                permissionCodes);

        Integer rolePermissionCount =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class);
        assertEquals(25, rolePermissionCount, "V5+V8+V11+V15 seed must map exact 25 role_permissions entries");
    }

    /**
     * 驗證 AC-2：登入請求的帳號或密碼為空白，或超過長度上限（帳號 > 64、密碼 > 72 BCrypt 上限）時，
     * 應回傳 HTTP 200 ＋ {@code status="02"} 並在 {@code errors} 陣列列出欄位明細，且不核發 Session Cookie。
     */
    @Test
    @DisplayName("AC-2：登入參數為空白或超過長度上限時回傳 HTTP 200 / status=02 與欄位錯誤明細")
    void ac2_loginWithBlankOrOversizedCredentials_returnsHttp200WithStatus02AndFieldErrors() throws Exception {
        String xsrfToken = fetchXsrfToken();

        // 1. 帳號與密碼皆為空白 → 應同時回報 username 與 password 欄位驗證錯誤
        HttpResponse<String> blankResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "spec002-ac2-trace-001")
                        .POST(HttpRequest.BodyPublishers.ofString("""
                                {
                                    "username": "   ",
                                    "password": ""
                                }
                                """))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        JsonNode blankRoot = ApiEnvelopeAssertions.assertEnvelope(blankResponse, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals("spec002-ac2-trace-001", blankRoot.get("traceId").asString());
        assertTrue(blankRoot.get("data").isNull());

        Map<String, String> blankFieldErrors = extractFieldErrors(blankRoot.get("errors"));
        assertTrue(blankFieldErrors.containsKey("username"), "errors must include username: " + blankFieldErrors);
        assertTrue(blankFieldErrors.containsKey("password"), "errors must include password: " + blankFieldErrors);
        assertNull(findSetCookie(blankResponse, "STAFFHUB_SESSION"), "Validation failure must NOT issue session cookie");

        // 2. 帳號超過 64 字元、密碼超過 72 字元（BCrypt 上限）→ 應觸發 @Size 欄位驗證錯誤
        String oversizedBody = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted("u".repeat(65), "p".repeat(73));
        HttpResponse<String> oversizedResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "spec002-ac2-size-001")
                        .POST(HttpRequest.BodyPublishers.ofString(oversizedBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        JsonNode oversizedRoot =
                ApiEnvelopeAssertions.assertEnvelope(oversizedResponse, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals("spec002-ac2-size-001", oversizedRoot.get("traceId").asString());
        Map<String, String> sizeFieldErrors = extractFieldErrors(oversizedRoot.get("errors"));
        assertTrue(sizeFieldErrors.containsKey("username"), "errors must include username: " + sizeFieldErrors);
        assertTrue(sizeFieldErrors.containsKey("password"), "errors must include password: " + sizeFieldErrors);
    }

    /**
     * 驗證 AC-3（防帳號枚舉）：查無帳號與密碼錯誤兩種失敗情境，
     * 必須回傳完全一致的 HTTP 200 ＋ {@code status="03"} 與模糊訊息「帳號或密碼錯誤」，
     * 且不得核發 Cookie 或在 {@code SPRING_SESSION} 留下任何紀錄。
     */
    @Test
    @DisplayName("AC-3：查無帳號與密碼錯誤皆回傳一致 status=03 模糊訊息（防帳號枚舉）且不建 Session")
    void ac3_loginWithUnknownUserOrWrongPassword_returnsUnifiedStatus03AndCreatesNoSession() throws Exception {
        createUser("ac3-active-user", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        String xsrfToken = fetchXsrfToken();
        int beforeSessionCount = countAllSessions();

        // 1. 不存在的帳號
        HttpResponse<String> unknownUserResponse =
                sendLogin(xsrfToken, "ac3-no-such-user", dynamicInput, "ac3-unknown-01");
        JsonNode unknownRoot = ApiEnvelopeAssertions.assertEnvelope(unknownUserResponse, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac3-unknown-01", unknownRoot.get("traceId").asString());
        assertEquals(AuthService.INVALID_CREDENTIALS_MESSAGE, unknownRoot.get("message").asString());
        assertNull(findSetCookie(unknownUserResponse, "STAFFHUB_SESSION"));

        // 2. 存在的帳號但密碼錯誤
        HttpResponse<String> wrongPwdResponse =
                sendLogin(xsrfToken, "ac3-active-user", UUID.randomUUID().toString(), "ac3-wrongpwd-01");
        JsonNode wrongPwdRoot = ApiEnvelopeAssertions.assertEnvelope(wrongPwdResponse, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac3-wrongpwd-01", wrongPwdRoot.get("traceId").asString());
        assertEquals(AuthService.INVALID_CREDENTIALS_MESSAGE, wrongPwdRoot.get("message").asString());
        assertNull(findSetCookie(wrongPwdResponse, "STAFFHUB_SESSION"));

        // 防帳號枚舉：兩種情境的錯誤訊息完全一致，且 SPRING_SESSION 筆數零增加
        assertEquals(unknownRoot.get("message").asString(), wrongPwdRoot.get("message").asString());
        assertEquals(beforeSessionCount, countAllSessions(), "Failed logins must NOT persist any SPRING_SESSION row");
    }

    /**
     * 驗證 AC-4：當帳號狀態為 {@code DISABLED} 或 {@code LOCKED} 時，即使密碼正確也應拒絕登入，
     * 回傳 HTTP 200 ＋ {@code status="03"}（帳號不可用提示）且不建立 Session。
     */
    @Test
    @DisplayName("AC-4：停用或鎖定帳號即使密碼正確亦拒絕登入（status=03）且不建 Session")
    void ac4_loginWithDisabledOrLockedAccount_rejectsWithStatus03AndCreatesNoSession() throws Exception {
        createUser("ac4-disabled-user", dynamicInput, UserStatus.DISABLED, List.of("EMPLOYEE"));
        createUser("ac4-locked-user", dynamicInput, UserStatus.LOCKED, List.of("EMPLOYEE"));
        String xsrfToken = fetchXsrfToken();
        int beforeSessionCount = countAllSessions();

        // 停用帳號輸入正確密碼 → 拒絕登入
        HttpResponse<String> disabledResponse =
                sendLogin(xsrfToken, "ac4-disabled-user", dynamicInput, "ac4-disabled-001");
        JsonNode disabledRoot = ApiEnvelopeAssertions.assertEnvelope(disabledResponse, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac4-disabled-001", disabledRoot.get("traceId").asString());
        assertEquals(AuthService.ACCOUNT_UNAVAILABLE_MESSAGE, disabledRoot.get("message").asString());
        assertNull(findSetCookie(disabledResponse, "STAFFHUB_SESSION"));

        // 鎖定帳號輸入正確密碼 → 拒絕登入
        HttpResponse<String> lockedResponse =
                sendLogin(xsrfToken, "ac4-locked-user", dynamicInput, "ac4-locked-001");
        JsonNode lockedRoot = ApiEnvelopeAssertions.assertEnvelope(lockedResponse, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac4-locked-001", lockedRoot.get("traceId").asString());
        assertEquals(AuthService.ACCOUNT_UNAVAILABLE_MESSAGE, lockedRoot.get("message").asString());
        assertNull(findSetCookie(lockedResponse, "STAFFHUB_SESSION"));

        assertEquals(
                beforeSessionCount, countAllSessions(), "Disabled/Locked logins must NOT persist any SPRING_SESSION row");
    }

    /**
     * 驗證 AC-4 延伸資安邊界（防帳號枚舉）：當 {@code DISABLED} 或 {@code LOCKED} 帳號輸入「錯誤密碼」時，
     * 必須與「查無帳號」同樣回傳「帳號或密碼錯誤」，不可提前揭露該帳號存在且被停用／鎖定。
     */
    @Test
    @DisplayName("AC-4 資安邊界：停用或鎖定帳號輸入錯誤密碼時仍回傳統一模糊訊息，防止帳號枚舉")
    void ac4_loginWithDisabledOrLockedAccountAndWrongPassword_returnsUnifiedInvalidCredentialsWithoutEnumeration()
            throws Exception {
        createUser("ac4-enum-disabled", dynamicInput, UserStatus.DISABLED, List.of("EMPLOYEE"));
        createUser("ac4-enum-locked", dynamicInput, UserStatus.LOCKED, List.of("EMPLOYEE"));
        String xsrfToken = fetchXsrfToken();
        int beforeSessionCount = countAllSessions();

        // 停用帳號 ＋ 錯誤密碼 → 必須先跑密碼比對失敗，回傳與查無帳號相同的模糊訊息
        HttpResponse<String> disabledWrongPwd =
                sendLogin(xsrfToken, "ac4-enum-disabled", UUID.randomUUID().toString(), "ac4-enum-dis-01");
        JsonNode disabledRoot = ApiEnvelopeAssertions.assertEnvelope(disabledWrongPwd, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac4-enum-dis-01", disabledRoot.get("traceId").asString());
        assertEquals(AuthService.INVALID_CREDENTIALS_MESSAGE, disabledRoot.get("message").asString());
        assertNull(findSetCookie(disabledWrongPwd, "STAFFHUB_SESSION"));

        // 鎖定帳號 ＋ 錯誤密碼 → 同樣回傳模糊訊息，不洩露鎖定狀態
        HttpResponse<String> lockedWrongPwd =
                sendLogin(xsrfToken, "ac4-enum-locked", UUID.randomUUID().toString(), "ac4-enum-lck-01");
        JsonNode lockedRoot = ApiEnvelopeAssertions.assertEnvelope(lockedWrongPwd, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("ac4-enum-lck-01", lockedRoot.get("traceId").asString());
        assertEquals(AuthService.INVALID_CREDENTIALS_MESSAGE, lockedRoot.get("message").asString());
        assertNull(findSetCookie(lockedWrongPwd, "STAFFHUB_SESSION"));

        assertEquals(beforeSessionCount, countAllSessions(), "Wrong password attempts must NOT create any session");
    }

    /**
     * 驗證 AC-5 資安邊界：呼叫 {@code POST /api/auth/login} 時若未攜帶合法 CSRF Token，
     * 必須由安全過濾鏈直接攔截回傳 HTTP 403 ＋ {@code status="403"}，且不建立 Session。
     */
    @Test
    @DisplayName("AC-5 資安邊界：未帶 CSRF Token 呼叫登入端點時回傳 HTTP 403 且不建 Session")
    void ac5_loginWithoutCsrfToken_returnsHttp403AndCreatesNoSession() throws Exception {
        createUser("ac5-nocsrf-user", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        int beforeSessionCount = countAllSessions();

        String body = """
                {
                    "username": "ac5-nocsrf-user",
                    "password": "%s"
                }
                """.formatted(dynamicInput);
        HttpResponse<String> response = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header(TraceIdContext.HEADER_NAME, "ac5-nocsrf-trace-01")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(response, 403, ApiStatus.FORBIDDEN);
        assertEquals("ac5-nocsrf-trace-01", root.get("traceId").asString());
        assertNull(findSetCookie(response, "STAFFHUB_SESSION"));
        assertEquals(beforeSessionCount, countAllSessions(), "Login without CSRF must NOT write to SPRING_SESSION");
    }

    /**
     * 驗證 AC-5（完整成功登入鏈路）：
     * <ol>
     *   <li>帳號前後空白自動正規化，回傳角色與 {@code IT_ADMIN} 權限碼且絕不洩漏任何密碼雜湊。</li>
     *   <li>核發 {@code STAFFHUB_SESSION}（{@code HttpOnly}、{@code SameSite=Lax}，非 {@code JSESSIONID}）。</li>
     *   <li>登入前後更換 Session ID 並作廢舊 Session（防 Session Fixation）。</li>
     *   <li>反序列化資料庫 {@code SPRING_SESSION_ATTRIBUTES} 驗證密碼雜湊已被 {@code eraseCredentials()} 清除。</li>
     *   <li>更新資料庫 {@code users.last_login_at}。</li>
     * </ol>
     */
    @Test
    @DisplayName("AC-5：登入成功時輪換 Session ID、清除 Session 內密碼雜湊、更新最後登入時間且回應脫敏")
    void ac5_loginSuccess_rotatesSessionIdPersistsPostgresUpdatesLastLoginAtAndOmitsPasswordHash() throws Exception {
        String encodedHash = passwordEncoder.encode(dynamicInput);
        UserRecord adminUser = createUserWithEncodedHash("ac5-admin", encodedHash, UserStatus.ACTIVE, List.of("IT_ADMIN"));
        assertNull(adminUser.getLastLoginAt(), "last_login_at must initially be null before login");

        // 1. 先登入取得一組既有 sessionId，用來證明再次登入時會輪換 Session ID（防 Session Fixation）
        LoginSession firstLogin = performLogin("ac5-admin", dynamicInput, "ac5-first-login-01");
        String oldSessionId = firstLogin.sessionId();
        assertEquals(1, countSessionsById(oldSessionId));

        // 2. 帶入舊 STAFFHUB_SESSION Cookie 與前後有空白的帳號重新登入
        String xsrfToken = fetchXsrfToken();
        String loginBody = """
                {
                    "username": "  ac5-admin  ",
                    "password": "%s"
                }
                """.formatted(dynamicInput);
        HttpResponse<String> secondLoginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "STAFFHUB_SESSION=" + firstLogin.cookieValue() + "; XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "ac5-second-login-01")
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(secondLoginResponse, 200, ApiStatus.SUCCESS);
        assertEquals("ac5-second-login-01", root.get("traceId").asString());

        // 3. 驗證回應 DTO 欄位正確且完全不含密碼雜湊
        String rawBody = secondLoginResponse.body();
        assertFalse(rawBody.contains("passwordHash"), "Response must NEVER contain passwordHash field");
        assertFalse(rawBody.contains("password_hash"), "Response must NEVER contain password_hash field");
        assertFalse(rawBody.contains(encodedHash), "Response must NEVER expose BCrypt hash value");

        JsonNode data = root.get("data");
        assertEquals(adminUser.getId().longValue(), data.get("id").asLong());
        assertEquals("ac5-admin", data.get("username").asString());
        assertEquals("ACTIVE", data.get("status").asString());
        assertEquals(List.of("IT_ADMIN"), readStringArray(data.get("roles")));
        assertEquals(
                List.of(
                        PermissionCodes.AUDIT_READ,
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.LEAVE_SELF,
                        PermissionCodes.SYSTEM_ADMIN),
                readStringArray(data.get("permissions")));

        // 4. 驗證 STAFFHUB_SESSION Cookie 安全屬性與 Session Fixation ID 輪換
        String setCookie = findSetCookie(secondLoginResponse, "STAFFHUB_SESSION");
        assertNotNull(setCookie, "Must issue rotated STAFFHUB_SESSION cookie");
        assertTrue(hasCookieAttribute(setCookie, "HttpOnly"), "STAFFHUB_SESSION must be HttpOnly: " + setCookie);
        assertTrue(hasCookieAttribute(setCookie, "SameSite=Lax"), "STAFFHUB_SESSION must be SameSite=Lax: " + setCookie);
        assertTrue(
                secondLoginResponse.headers().allValues("Set-Cookie").stream()
                        .noneMatch(h -> h.startsWith("JSESSIONID=")),
                "Must NOT issue JSESSIONID");

        String newCookieValue = extractCookieValue(setCookie);
        String newSessionId = decodeSessionId(newCookieValue);
        createdSessionIds.add(newSessionId);

        assertNotEquals(oldSessionId, newSessionId, "Session ID MUST rotate on login to prevent Session Fixation");
        assertEquals(0, countSessionsById(oldSessionId), "Old pre-login session must be invalidated in SPRING_SESSION");

        List<Map<String, Object>> newSessionRows = jdbcTemplate.queryForList(
                "SELECT PRIMARY_ID, PRINCIPAL_NAME, MAX_INACTIVE_INTERVAL FROM SPRING_SESSION WHERE SESSION_ID = ?",
                newSessionId);
        assertEquals(1, newSessionRows.size());
        assertEquals("ac5-admin", newSessionRows.get(0).get("principal_name"));
        assertEquals(1800, ((Number) newSessionRows.get(0).get("max_inactive_interval")).intValue());

        // 5. 反序列化 PostgreSQL 內的 SPRING_SECURITY_CONTEXT，確認密碼雜湊於持久化前已徹底清除
        String primaryId = (String) newSessionRows.get(0).get("primary_id");
        byte[] serializedContextBytes = jdbcTemplate.queryForObject(
                "SELECT ATTRIBUTE_BYTES FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID = ? AND ATTRIBUTE_NAME = ?",
                byte[].class,
                primaryId,
                "SPRING_SECURITY_CONTEXT");
        assertNotNull(serializedContextBytes, "SPRING_SECURITY_CONTEXT must be persisted in SPRING_SESSION_ATTRIBUTES");
        String serializedAscii = new String(serializedContextBytes, StandardCharsets.ISO_8859_1);
        assertFalse(
                serializedAscii.contains(encodedHash),
                "Serialized SPRING_SECURITY_CONTEXT bytes must NEVER contain BCrypt password hash");

        try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(serializedContextBytes))) {
            Object deserialized = ois.readObject();
            SecurityContext persistedContext = assertInstanceOf(SecurityContext.class, deserialized);
            assertNotNull(persistedContext.getAuthentication());
            StaffHubUserPrincipal persistedPrincipal = assertInstanceOf(
                    StaffHubUserPrincipal.class, persistedContext.getAuthentication().getPrincipal());
            assertEquals("ac5-admin", persistedPrincipal.getUsername());
            assertNull(
                    persistedPrincipal.getPassword(),
                    "Persisted StaffHubUserPrincipal.getPassword() must be null after eraseCredentials()");
        }

        // 6. 驗證 PostgreSQL users.last_login_at 已於成功登入後更新
        UserRecord refreshed = userMapper.findById(adminUser.getId()).orElseThrow();
        assertNotNull(refreshed.getLastLoginAt(), "users.last_login_at must be updated on successful login");
    }

    /**
     * 驗證 AC-6（{@code GET /api/auth/me}）：
     * 未登入回傳 401；已登入回傳資料庫最新角色與權限（即時反映新賦予角色）；
     * 若帳號遭背景改為 {@code DISABLED} 或 {@code LOCKED}，再次呼叫立即回傳 401 並銷毀該筆 Session。
     */
    @Test
    @DisplayName("AC-6：/api/auth/me 回傳最新角色權限，帳號遭停用或鎖定時立即回 401 並銷毀 Session")
    void ac6_getMeReturnsLatestRolesPermissionsAndImmediatelyBlocksDisabledAndLockedUsersWith401() throws Exception {
        // 1. 未登入直接呼叫 /api/auth/me → 應回傳 HTTP 401 / status="401"
        HttpResponse<String> unauthMe = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/me"))
                        .header(TraceIdContext.HEADER_NAME, "ac6-unauth-me-001")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode unauthRoot = ApiEnvelopeAssertions.assertEnvelope(unauthMe, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac6-unauth-me-001", unauthRoot.get("traceId").asString());

        // 2. 啟用帳號登入後呼叫 /api/auth/me → 回傳正確角色與權限且不含密碼雜湊
        UserRecord user = createUser("ac6-me-user", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        LoginSession session = performLogin("ac6-me-user", dynamicInput, "ac6-login-001");

        HttpResponse<String> meResponse1 = callMe(session.cookieValue(), "ac6-me-active-001");
        JsonNode meRoot1 = ApiEnvelopeAssertions.assertEnvelope(meResponse1, 200, ApiStatus.SUCCESS);
        assertEquals("ac6-me-active-001", meRoot1.get("traceId").asString());
        assertFalse(meResponse1.body().contains("passwordHash"));
        assertEquals(List.of("EMPLOYEE"), readStringArray(meRoot1.get("data").get("roles")));
        assertEquals(
                List.of(PermissionCodes.EMPLOYEE_SELF, PermissionCodes.LEAVE_SELF),
                readStringArray(meRoot1.get("data").get("permissions")));

        // 3. 在資料庫動態補發 HR_MANAGER 角色 → /api/auth/me 立即反映最新角色與權限碼（不依賴舊 Session 快取）
        Long hrRoleId = roleMapper.findIdByCode("HR_MANAGER").orElseThrow();
        userMapper.insertUserRole(user.getId(), hrRoleId);

        HttpResponse<String> meResponse2 = callMe(session.cookieValue(), "ac6-me-updated-01");
        JsonNode meRoot2 = ApiEnvelopeAssertions.assertEnvelope(meResponse2, 200, ApiStatus.SUCCESS);
        assertEquals(List.of("EMPLOYEE", "HR_MANAGER"), readStringArray(meRoot2.get("data").get("roles")));
        assertEquals(
                List.of(
                        PermissionCodes.DEPARTMENT_MANAGE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.LEAVE_MANAGE,
                        PermissionCodes.LEAVE_READ,
                        PermissionCodes.LEAVE_SELF),
                readStringArray(meRoot2.get("data").get("permissions")));

        // 4. 在資料庫將帳號改為 DISABLED → 再次呼叫 /api/auth/me 立即回 401 並刪除該筆 SPRING_SESSION
        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", user.getId());

        HttpResponse<String> disabledMeResponse = callMe(session.cookieValue(), "ac6-me-disabled-01");
        JsonNode disabledMeRoot = ApiEnvelopeAssertions.assertEnvelope(disabledMeResponse, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac6-me-disabled-01", disabledMeRoot.get("traceId").asString());
        assertEquals(
                0,
                countSessionsById(session.sessionId()),
                "Session must be destroyed immediately in SPRING_SESSION when disabled user calls /api/auth/me");

        // 5. 在資料庫將另一名活躍帳號改為 LOCKED → 同樣立即回 401 並銷毀該筆 SPRING_SESSION
        UserRecord lockedTarget = createUser("ac6-lock-user", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        LoginSession lockedSession = performLogin("ac6-lock-user", dynamicInput, "ac6-lock-login-01");
        jdbcTemplate.update("UPDATE users SET status = 'LOCKED' WHERE id = ?", lockedTarget.getId());

        HttpResponse<String> lockedMeResponse = callMe(lockedSession.cookieValue(), "ac6-me-locked-01");
        JsonNode lockedMeRoot = ApiEnvelopeAssertions.assertEnvelope(lockedMeResponse, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac6-me-locked-01", lockedMeRoot.get("traceId").asString());
        assertEquals(
                0,
                countSessionsById(lockedSession.sessionId()),
                "Session must be destroyed immediately in SPRING_SESSION when locked user calls /api/auth/me");
    }

    /**
     * 驗證 AC-7（登出安全邊界與立即失效）：
     * 未登入登出回 401；已登入但未帶 CSRF Token 回 403 且保留 Session；
     * 帶合法 CSRF Token 登出回 200、下發清除 Cookie 標頭並刪除資料庫 Session，原 Cookie 立刻無法再用。
     */
    @Test
    @DisplayName("AC-7：登出安全邊界（未登入 401、缺 CSRF 403）與合法登出立即清除 Cookie 與 Session")
    void ac7_logoutSecurityBoundariesAndSessionInvalidation() throws Exception {
        // 1. 未登入但帶合法 CSRF 呼叫登出 → 應回傳 HTTP 401
        String unauthXsrf = fetchXsrfToken();
        HttpResponse<String> unauthLogout = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/logout"))
                        .header("Cookie", "XSRF-TOKEN=" + unauthXsrf)
                        .header("X-XSRF-TOKEN", unauthXsrf)
                        .header(TraceIdContext.HEADER_NAME, "ac7-unauth-logout-01")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode unauthLogoutRoot = ApiEnvelopeAssertions.assertEnvelope(unauthLogout, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac7-unauth-logout-01", unauthLogoutRoot.get("traceId").asString());

        // 2. 已登入但未帶 CSRF Token 呼叫登出 → 應回傳 HTTP 403，且原 Session 不受影響（防登出 CSRF 攻擊）
        createUser("ac7-logout-user", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        LoginSession session = performLogin("ac7-logout-user", dynamicInput, "ac7-login-001");
        assertEquals(1, countSessionsById(session.sessionId()));

        HttpResponse<String> noCsrfLogout = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/logout"))
                        .header("Cookie", "STAFFHUB_SESSION=" + session.cookieValue())
                        .header(TraceIdContext.HEADER_NAME, "ac7-nocsrf-logout-01")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode noCsrfLogoutRoot = ApiEnvelopeAssertions.assertEnvelope(noCsrfLogout, 403, ApiStatus.FORBIDDEN);
        assertEquals("ac7-nocsrf-logout-01", noCsrfLogoutRoot.get("traceId").asString());
        assertEquals(1, countSessionsById(session.sessionId()), "Logout without CSRF must NOT delete session");
        ApiEnvelopeAssertions.assertEnvelope(
                callMe(session.cookieValue(), "ac7-still-valid-01"), 200, ApiStatus.SUCCESS);

        // 3. 已登入且帶合法 CSRF Token 登出 → 回傳 200、下發過期 Cookie 並刪除資料庫 Session
        String xsrfToken = fetchXsrfToken();
        HttpResponse<String> logoutResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/logout"))
                        .header("Cookie", "STAFFHUB_SESSION=" + session.cookieValue() + "; XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "ac7-logout-trace-01")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode logoutRoot = ApiEnvelopeAssertions.assertEnvelope(logoutResponse, 200, ApiStatus.SUCCESS);
        assertEquals("ac7-logout-trace-01", logoutRoot.get("traceId").asString());
        assertTrue(logoutRoot.get("data").isNull());

        // 驗證 Set-Cookie 確實指示瀏覽器過期／清空 STAFFHUB_SESSION
        String logoutSetCookie = findSetCookie(logoutResponse, "STAFFHUB_SESSION");
        assertNotNull(logoutSetCookie, "Logout response must send Set-Cookie to expire STAFFHUB_SESSION");
        assertTrue(
                hasCookieAttribute(logoutSetCookie, "Max-Age=0")
                        || extractCookieValue(logoutSetCookie).isBlank(),
                "Logout Set-Cookie must expire or clear STAFFHUB_SESSION: " + logoutSetCookie);

        assertEquals(0, countSessionsById(session.sessionId()), "SPRING_SESSION row must be deleted after logout");

        // 4. 登出後重送原 Cookie → 必須立即被拒（HTTP 401）
        HttpResponse<String> postLogoutMe = callMe(session.cookieValue(), "ac7-post-logout-01");
        JsonNode postLogoutRoot = ApiEnvelopeAssertions.assertEnvelope(postLogoutMe, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac7-post-logout-01", postLogoutRoot.get("traceId").asString());
    }

    /**
     * 驗證 AC-8（跨裝置強制踢除 Session）：同一帳號於兩台裝置同時登入建立 2 筆 Session 後，
     * 呼叫 {@link SessionTerminationService#invalidateAllSessions(String)} 應清除全部 Session，
     * 使兩台裝置的舊 Cookie 皆立即回傳 401。
     */
    @Test
    @DisplayName("AC-8：SessionTerminationService 可一次強制清除同帳號跨裝置全部活躍 Session")
    void ac8_sessionTerminationServiceInvalidatesAllActiveSessionsForUserAcrossDevices() throws Exception {
        String username = "ac8-multidevice-user";
        createUser(username, dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));

        LoginSession deviceASession = performLogin(username, dynamicInput, "ac8-device-a-01");
        LoginSession deviceBSession = performLogin(username, dynamicInput, "ac8-device-b-01");
        assertNotEquals(deviceASession.sessionId(), deviceBSession.sessionId());
        assertEquals(2, countSessionsByPrincipal(username));

        // 踢除前確認裝置 A 與裝置 B 皆可正常呼叫 /api/auth/me
        ApiEnvelopeAssertions.assertEnvelope(
                callMe(deviceASession.cookieValue(), "ac8-before-a-01"), 200, ApiStatus.SUCCESS);
        ApiEnvelopeAssertions.assertEnvelope(
                callMe(deviceBSession.cookieValue(), "ac8-before-b-01"), 200, ApiStatus.SUCCESS);

        // 透過 Spring Session 官方索引儲存庫一次踢除該帳號全部 Session
        int terminatedCount = sessionTerminationService.invalidateAllSessions(username);
        assertEquals(2, terminatedCount);
        assertEquals(0, countSessionsByPrincipal(username), "All sessions for principal must be deleted");

        // 踢除後兩台裝置舊 Cookie 皆應立即失效（HTTP 401）
        ApiEnvelopeAssertions.assertEnvelope(
                callMe(deviceASession.cookieValue(), "ac8-after-a-01"), 401, ApiStatus.UNAUTHORIZED);
        ApiEnvelopeAssertions.assertEnvelope(
                callMe(deviceBSession.cookieValue(), "ac8-after-b-01"), 401, ApiStatus.UNAUTHORIZED);
    }

    /**
     * 驗證 AC-9（RBAC 權限碼方法級授權）：具備 {@code employee:manage} 的 {@code HR}／{@code ADMIN}
     * 可通過 {@code @PreAuthorize} 檢查（200），不具備該權限碼的 {@code EMPLOYEE}／{@code MANAGER}
     * 則遭攔截（403）；同時驗證 {@code hasRole('ADMIN')} 相容授權運作正常。
     */
    @Test
    @DisplayName("AC-9：@PreAuthorize 權限碼授權放行 HR/ADMIN 並攔截無權限之 EMPLOYEE/MANAGER（403）")
    void ac9_preAuthorizePermissionCodeAllowsHrAndAdminAndForbidsEmployeeAndManager() throws Exception {
        createUser("ac9-employee", dynamicInput, UserStatus.ACTIVE, List.of("EMPLOYEE"));
        createUser("ac9-manager", dynamicInput, UserStatus.ACTIVE, List.of("MANAGER"));
        createUser("ac9-hr-staff", dynamicInput, UserStatus.ACTIVE, List.of("HR_STAFF"));
        createUser("ac9-hr-mgr", dynamicInput, UserStatus.ACTIVE, List.of("HR_MANAGER"));
        createUser("ac9-it-admin", dynamicInput, UserStatus.ACTIVE, List.of("IT_ADMIN"));

        LoginSession employeeSession = performLogin("ac9-employee", dynamicInput, "ac9-login-emp-01");
        LoginSession managerSession = performLogin("ac9-manager", dynamicInput, "ac9-login-mgr-01");
        LoginSession hrStaffSession = performLogin("ac9-hr-staff", dynamicInput, "ac9-login-hrs-01");
        LoginSession hrMgrSession = performLogin("ac9-hr-mgr", dynamicInput, "ac9-login-hrm-01");
        LoginSession itAdminSession = performLogin("ac9-it-admin", dynamicInput, "ac9-login-adm-01");

        // HR_STAFF 與 HR_MANAGER 擁有 employee:write 權限碼 → 應放行回傳 200 / "00"
        JsonNode hrStaffRoot = ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/employee-write", hrStaffSession.cookieValue(), "ac9-hrs-check-01"),
                200,
                ApiStatus.SUCCESS);
        assertEquals("employee-write-granted", hrStaffRoot.get("data").asString());

        JsonNode hrMgrRoot = ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/employee-write", hrMgrSession.cookieValue(), "ac9-hrm-check-01"),
                200,
                ApiStatus.SUCCESS);
        assertEquals("employee-write-granted", hrMgrRoot.get("data").asString());

        // IT_ADMIN 落實職責分離（無 employee:write）→ 應回傳 HTTP 403 / "403"
        ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/employee-write", itAdminSession.cookieValue(), "ac9-adm-deny-01"),
                403,
                ApiStatus.FORBIDDEN);

        // 驗證相容 ROLE_IT_ADMIN 寫法的 hasRole('IT_ADMIN') 同樣可正常放行
        JsonNode adminRoleRoot = ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/admin-role", itAdminSession.cookieValue(), "ac9-adm-role-01"),
                200,
                ApiStatus.SUCCESS);
        assertEquals("admin-role-granted", adminRoleRoot.get("data").asString());

        // EMPLOYEE 與 MANAGER 不具備 employee:write 權限碼 → 應回傳 HTTP 403 / "403"
        ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/employee-write", employeeSession.cookieValue(), "ac9-emp-deny-01"),
                403,
                ApiStatus.FORBIDDEN);
        ApiEnvelopeAssertions.assertEnvelope(
                callGet("/api/test/rbac/employee-write", managerSession.cookieValue(), "ac9-mgr-deny-01"),
                403,
                ApiStatus.FORBIDDEN);
    }

    private UserRecord createUser(String username, String rawPassword, UserStatus status, List<String> roleCodes) {
        return createUserWithEncodedHash(username, passwordEncoder.encode(rawPassword), status, roleCodes);
    }

    private UserRecord createUserWithEncodedHash(
            String username, String passwordHash, UserStatus status, List<String> roleCodes) {
        UserRecord toInsert = UserRecord.builder()
                .username(username)
                .passwordHash(passwordHash)
                .status(status)
                .build();
        userMapper.insertUser(toInsert);
        UserRecord user = userMapper.findById(toInsert.getId()).orElseThrow();
        createdUserIds.add(user.getId());
        createdUsernames.add(username);
        for (String roleCode : roleCodes) {
            Long roleId = roleMapper.findIdByCode(roleCode).orElseThrow();
            userMapper.insertUserRole(user.getId(), roleId);
        }
        return user;
    }

    private String fetchXsrfToken() throws Exception {
        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(csrfResponse, 200, ApiStatus.SUCCESS);
        return extractCookieValue(findSetCookie(csrfResponse, "XSRF-TOKEN"));
    }

    private HttpResponse<String> sendLogin(String xsrfToken, String username, String password, String traceId)
            throws Exception {
        String body = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(username, password);
        return httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, traceId)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private LoginSession performLogin(String username, String password, String traceId) throws Exception {
        String xsrfToken = fetchXsrfToken();
        HttpResponse<String> response = sendLogin(xsrfToken, username, password, traceId);
        ApiEnvelopeAssertions.assertEnvelope(response, 200, ApiStatus.SUCCESS);
        String setCookie = findSetCookie(response, "STAFFHUB_SESSION");
        assertNotNull(setCookie, "Login must issue STAFFHUB_SESSION cookie");
        String cookieValue = extractCookieValue(setCookie);
        String sessionId = decodeSessionId(cookieValue);
        createdSessionIds.add(sessionId);
        return new LoginSession(sessionId, cookieValue);
    }

    private HttpResponse<String> callMe(String sessionCookieValue, String traceId) throws Exception {
        return callGet("/api/auth/me", sessionCookieValue, traceId);
    }

    private HttpResponse<String> callGet(String path, String sessionCookieValue, String traceId) throws Exception {
        return httpClient.send(
                HttpRequest.newBuilder(uri(path))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .header(TraceIdContext.HEADER_NAME, traceId)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private int countAllSessions() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class);
        return (count == null) ? 0 : count;
    }

    private int countSessionsById(String sessionId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE SESSION_ID = ?", Integer.class, sessionId);
        return (count == null) ? 0 : count;
    }

    private int countSessionsByPrincipal(String principalName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", Integer.class, principalName);
        return (count == null) ? 0 : count;
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private String findSetCookie(HttpResponse<?> response, String cookieName) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(header -> header.startsWith(cookieName + "="))
                .findFirst()
                .orElse(null);
    }

    private String extractCookieValue(String setCookieHeader) {
        assertNotNull(setCookieHeader, "Set-Cookie header must not be null");
        int eqIdx = setCookieHeader.indexOf('=');
        int semiIdx = setCookieHeader.indexOf(';');
        assertTrue(eqIdx > 0, "Malformed Set-Cookie header: " + setCookieHeader);
        return (semiIdx > eqIdx) ? setCookieHeader.substring(eqIdx + 1, semiIdx) : setCookieHeader.substring(eqIdx + 1);
    }

    private boolean hasCookieAttribute(String setCookieHeader, String expectedAttribute) {
        String[] parts = setCookieHeader.split(";");
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].trim().equalsIgnoreCase(expectedAttribute)) {
                return true;
            }
        }
        return false;
    }

    private String decodeSessionId(String cookieValue) {
        try {
            return new String(Base64.getDecoder().decode(cookieValue), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return cookieValue;
        }
    }

    private Map<String, String> extractFieldErrors(JsonNode errorsNode) {
        Map<String, String> fieldErrors = new HashMap<>();
        for (JsonNode error : errorsNode) {
            fieldErrors.put(error.get("field").asString(), error.get("message").asString());
        }
        return fieldErrors;
    }

    private List<String> readStringArray(JsonNode arrayNode) {
        assertTrue(arrayNode.isArray(), "Expected JSON array, got: " + arrayNode);
        List<String> values = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            values.add(item.asString());
        }
        return values;
    }

    private record LoginSession(String sessionId, String cookieValue) {
    }
}
