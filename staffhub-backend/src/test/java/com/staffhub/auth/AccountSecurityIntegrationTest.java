package com.staffhub.auth;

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
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec-008 帳號安全基線整合測試（個人修改密碼、強制改密後端護欄、登入失敗暫時鎖定與管理員解鎖）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("Spec-008 帳號安全基線整合測試")
class AccountSecurityIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private RoleMapper roleMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String username : createdUsernames) {
            jdbcTemplate.update("DELETE FROM audit_logs WHERE target_label = ?", username);
            jdbcTemplate.update("DELETE FROM spring_session WHERE principal_name = ?", username);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
        createdUsernames.clear();
    }

    @Test
    @DisplayName("AC-1/AC-2/AC-3/AC-5：強制改密攔截 403、本人改密成功解除攔截且稽核不含明文密碼")
    void forcedChangePasswordAndSelfChangeFlow() throws Exception {
        String username = createUser("sec_pwd_", "InitPass1", "EMPLOYEE", true);
        TestSession session = newSession();
        session.fetchCsrf();

        HttpResponse<String> loginRes = session.postJson(
                "/api/auth/login", Map.of("username", username, "password", "InitPass1"));
        assertEquals(200, loginRes.statusCode());
        JsonNode loginBody = ApiEnvelopeAssertions.assertEnvelope(loginRes, 200, ApiStatus.SUCCESS);
        assertTrue(loginBody.path("data").path("mustChangePassword").asBoolean());

        // 強制改密期間，業務 API 須被後端攔截回傳 403
        HttpResponse<String> blockedRes = session.get("/api/employees/me");
        assertEquals(403, blockedRes.statusCode());

        // 舊密碼錯誤 -> 03
        HttpResponse<String> wrongOldRes = session.postJson(
                "/api/auth/change-password",
                Map.of("currentPassword", "WrongPass1", "newPassword", "NewPass22"));
        ApiEnvelopeAssertions.assertEnvelope(wrongOldRes, 200, ApiStatus.BUSINESS_ERROR);

        // 新舊相同 -> 03
        HttpResponse<String> sameRes = session.postJson(
                "/api/auth/change-password",
                Map.of("currentPassword", "InitPass1", "newPassword", "InitPass1"));
        ApiEnvelopeAssertions.assertEnvelope(sameRes, 200, ApiStatus.BUSINESS_ERROR);

        // 弱密碼 -> 02
        HttpResponse<String> weakRes = session.postJson(
                "/api/auth/change-password",
                Map.of("currentPassword", "InitPass1", "newPassword", "onlyletters"));
        ApiEnvelopeAssertions.assertEnvelope(weakRes, 200, ApiStatus.VALIDATION_ERROR);

        // 正常改密 -> 成功且 mustChangePassword 變為 false
        HttpResponse<String> okRes = session.postJson(
                "/api/auth/change-password",
                Map.of("currentPassword", "InitPass1", "newPassword", "NewPass22"));
        JsonNode okBody = ApiEnvelopeAssertions.assertEnvelope(okRes, 200, ApiStatus.SUCCESS);
        assertFalse(okBody.path("data").path("mustChangePassword").asBoolean());

        // 改密後 GET /api/auth/me 反映最新狀態
        HttpResponse<String> meRes = session.get("/api/auth/me");
        assertEquals(200, meRes.statusCode());
        assertFalse(readJson(meRes.body()).path("data").path("mustChangePassword").asBoolean());

        // 稽核日誌不含明文密碼
        String auditJson = jdbcTemplate.queryForObject(
                "SELECT after_data::text FROM audit_logs WHERE target_label = ? AND action = 'CHANGE_PASSWORD' LIMIT 1",
                String.class,
                username);
        assertNotNull(auditJson);
        assertFalse(auditJson.contains("InitPass1"));
        assertFalse(auditJson.contains("NewPass22"));

        // 舊密碼已無法登入、新密碼可登入
        TestSession relogin = newSession();
        relogin.fetchCsrf();
        HttpResponse<String> oldLogin = relogin.postJson(
                "/api/auth/login", Map.of("username", username, "password", "InitPass1"));
        ApiEnvelopeAssertions.assertEnvelope(oldLogin, 200, ApiStatus.BUSINESS_ERROR);

        HttpResponse<String> newLogin = relogin.postJson(
                "/api/auth/login", Map.of("username", username, "password", "NewPass22"));
        ApiEnvelopeAssertions.assertEnvelope(newLogin, 200, ApiStatus.SUCCESS);
    }

    @Test
    @DisplayName("AC-6/AC-7/AC-9/AC-10：連續 5 次密碼錯誤暫時鎖定、防枚舉訊息一致、管理員解鎖後可登入")
    void loginLockoutAntiEnumerationAndAdminUnlock() throws Exception {
        String username = createUser("sec_lock_", "ValidPass1", "EMPLOYEE", false);
        String adminUsername = createUser("sec_admin_", "AdminPass1", "IT_ADMIN", false);

        TestSession client = newSession();
        client.fetchCsrf();

        String unknownMsg = readJson(client.postJson(
                        "/api/auth/login", Map.of("username", "non_exist_" + UUID.randomUUID(), "password", "Wrong123"))
                .body()).path("message").asText();

        for (int i = 0; i < 5; i++) {
            HttpResponse<String> failRes = client.postJson(
                    "/api/auth/login", Map.of("username", username, "password", "WrongPass9"));
            JsonNode body = ApiEnvelopeAssertions.assertEnvelope(failRes, 200, ApiStatus.BUSINESS_ERROR);
            assertEquals(unknownMsg, body.path("message").asText());
        }

        UserRecord locked = userMapper.findByUsername(username).orElseThrow();
        assertEquals(5, locked.getFailedLoginCount());
        assertNotNull(locked.getLockedUntil());

        // 暫時鎖定期間，輸入「正確密碼」也拒絕並提示暫時鎖定
        HttpResponse<String> correctWhileLocked = client.postJson(
                "/api/auth/login", Map.of("username", username, "password", "ValidPass1"));
        JsonNode lockedBody = ApiEnvelopeAssertions.assertEnvelope(correctWhileLocked, 200, ApiStatus.BUSINESS_ERROR);
        assertTrue(lockedBody.path("message").asText().contains("暫時鎖定"));

        // 管理員解鎖
        TestSession adminSession = newSession();
        adminSession.fetchCsrf();
        ApiEnvelopeAssertions.assertEnvelope(
                adminSession.postJson(
                        "/api/auth/login", Map.of("username", adminUsername, "password", "AdminPass1")),
                200,
                ApiStatus.SUCCESS);

        HttpResponse<String> unlockRes = adminSession.postJson("/api/admin/users/" + locked.getId() + "/unlock", Map.of());
        ApiEnvelopeAssertions.assertEnvelope(unlockRes, 200, ApiStatus.SUCCESS);

        UserRecord unlocked = userMapper.findByUsername(username).orElseThrow();
        assertEquals(0, unlocked.getFailedLoginCount());
        assertNull(unlocked.getLockedUntil());

        // 解鎖後可正常登入
        TestSession afterUnlock = newSession();
        afterUnlock.fetchCsrf();
        HttpResponse<String> okLogin = afterUnlock.postJson(
                "/api/auth/login", Map.of("username", username, "password", "ValidPass1"));
        ApiEnvelopeAssertions.assertEnvelope(okLogin, 200, ApiStatus.SUCCESS);
    }

    private String createUser(String prefix, String rawPassword, String roleCode, boolean mustChange) {
        String username = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        UserRecord user = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .status(UserStatus.ACTIVE)
                .mustChangePassword(mustChange)
                .build();
        userMapper.insertUser(user);
        Long roleId = roleMapper.findIdByCode(roleCode).orElseThrow();
        userMapper.insertUserRole(user.getId(), roleId);
        createdUserIds.add(user.getId());
        createdUsernames.add(username);
        return username;
    }

    private JsonNode readJson(String body) {
        return objectMapper.readTree(body);
    }

    private TestSession newSession() {
        return new TestSession("http://localhost:" + port, objectMapper);
    }

    private static final class TestSession {
        private final String baseUrl;
        private final ObjectMapper mapper;
        private final HttpClient client = HttpClient.newHttpClient();
        private final Map<String, String> cookies = new HashMap<>();

        TestSession(String baseUrl, ObjectMapper mapper) {
            this.baseUrl = baseUrl;
            this.mapper = mapper;
        }

        void fetchCsrf() throws Exception {
            get("/api/auth/csrf");
        }

        HttpResponse<String> get(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).GET();
            applyCookies(builder);
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            storeCookies(response);
            return response;
        }

        HttpResponse<String> postJson(String path, Object body) throws Exception {
            String json = mapper.writeValueAsString(body);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            applyCookies(builder);
            String xsrf = cookies.get("XSRF-TOKEN");
            if (xsrf != null && !xsrf.isBlank()) {
                builder.header("X-XSRF-TOKEN", xsrf);
            }
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            storeCookies(response);
            return response;
        }

        private void applyCookies(HttpRequest.Builder builder) {
            if (!cookies.isEmpty()) {
                String header = cookies.entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .reduce((a, b) -> a + "; " + b)
                        .orElse("");
                builder.header("Cookie", header);
            }
        }

        private void storeCookies(HttpResponse<String> response) {
            for (String setCookie : response.headers().allValues("Set-Cookie")) {
                String pair = setCookie.split(";", 2)[0];
                int eq = pair.indexOf('=');
                if (eq > 0) {
                    String name = pair.substring(0, eq).trim();
                    String val = pair.substring(eq + 1).trim();
                    if (val.isEmpty()) {
                        cookies.remove(name);
                    } else {
                        cookies.put(name, val);
                    }
                }
            }
        }
    }
}
