package com.staffhub.infra;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spring Session JDBC 與完整 Tomcat HTTP 安全過濾鏈端對端整合測試（對應 Spec-001 AC-10）。
 *
 * <p>透過真實 {@link HttpClient} 呼叫隨機埠 Tomcat，驗證 Cookie 標頭屬性（{@code STAFFHUB_SESSION}、
 * {@code XSRF-TOKEN}、{@code HttpOnly}、{@code SameSite=Lax}）、PostgreSQL {@code SPRING_SESSION} 持久化，
 * 以及 401／403／404／500 全鏈路統一信封與脫敏機制。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(CoreInfraProbeController.class)
@DisplayName("Spring Session JDBC 與真實 HTTP 安全鏈路整合測試")
class SpringSessionJdbcIntegrationTest {

    private static final String QA_USERNAME = "qa-session-employee";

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

    private final HttpClient httpClient =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private final List<String> createdSessionIds = new ArrayList<>();
    private Long createdUserId;

    @BeforeEach
    void setUpTestUser() {
        UserRecord toInsert = UserRecord.builder()
                .username(QA_USERNAME)
                .passwordHash(passwordEncoder.encode(dynamicInput))
                .status(UserStatus.ACTIVE)
                .build();
        userMapper.insertUser(toInsert);
        createdUserId = toInsert.getId();
        Long employeeRoleId = roleMapper.findIdByCode("EMPLOYEE").orElseThrow();
        userMapper.insertUserRole(createdUserId, employeeRoleId);
    }

    @AfterEach
    void cleanUpTestSessionsAndUser() {
        for (String sessionId : createdSessionIds) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE SESSION_ID = ?)",
                    sessionId);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE SESSION_ID = ?", sessionId);
        }
        createdSessionIds.clear();

        jdbcTemplate.update(
                "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?)",
                QA_USERNAME);
        jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", QA_USERNAME);

        if (createdUserId != null) {
            jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", createdUserId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", createdUserId);
            createdUserId = null;
        }
    }

    /**
     * 驗證真實 HTTP 登入流程：先領取 {@code XSRF-TOKEN}（非 HttpOnly、SameSite=Lax）→ 帶 CSRF 登入成功 →
     * 核發 {@code STAFFHUB_SESSION}（HttpOnly、SameSite=Lax，非 JSESSIONID）→ PostgreSQL
     * {@code SPRING_SESSION}／{@code SPRING_SESSION_ATTRIBUTES} 確實寫入 30 分鐘逾時紀錄 → 持 Cookie 可呼叫受保護 API。
     */
    @Test
    @DisplayName("AC-10：真實 HTTP 登入正確核發 STAFFHUB_SESSION Cookie、寫入 PostgreSQL 並可存取受保護端點")
    void ac10_realHttpSessionCreation_setsStaffhubSessionCookieWithSecurityAttributesAndPersistsToPostgres()
            throws Exception {
        // 1. 先呼叫免登入白名單 GET /api/auth/csrf 領取 XSRF-TOKEN（確認非 HttpOnly 且帶 SameSite=Lax）
        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        JsonNode csrfRoot = ApiEnvelopeAssertions.assertEnvelope(csrfResponse, 200, ApiStatus.SUCCESS);
        assertTrue(csrfRoot.get("data").isNull());

        String xsrfSetCookie = findSetCookie(csrfResponse, "XSRF-TOKEN");
        assertNotNull(xsrfSetCookie, "GET /api/auth/csrf must return Set-Cookie for XSRF-TOKEN");
        assertFalse(
                xsrfSetCookie.toLowerCase().contains("httponly"),
                "XSRF-TOKEN cookie must NOT be HttpOnly: " + xsrfSetCookie);
        assertTrue(
                hasCookieAttribute(xsrfSetCookie, "SameSite=Lax"),
                "XSRF-TOKEN cookie must include SameSite=Lax: " + xsrfSetCookie);
        String xsrfToken = extractCookieValue(xsrfSetCookie);
        assertFalse(xsrfToken.isBlank());

        // 2. 帶合法 CSRF 呼叫正式登入端點 POST /api/auth/login 建立真實 Session
        String loginBody = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(QA_USERNAME, dynamicInput);
        HttpResponse<String> loginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "ac10-session-trace-001")
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode loginRoot = ApiEnvelopeAssertions.assertEnvelope(loginResponse, 200, ApiStatus.SUCCESS);
        assertEquals("ac10-session-trace-001", loginRoot.get("traceId").asString());
        assertEquals(QA_USERNAME, loginRoot.get("data").get("username").asString());

        // 3. 驗證回應 Set-Cookie：核發 STAFFHUB_SESSION（非 JSESSIONID），且帶 HttpOnly 與 SameSite=Lax
        List<String> allSetCookies = loginResponse.headers().allValues("Set-Cookie");
        assertTrue(
                allSetCookies.stream().noneMatch(c -> c.startsWith("JSESSIONID=")),
                "Must NOT expose default JSESSIONID cookie; Set-Cookie=" + allSetCookies);

        String sessionSetCookie = findSetCookie(loginResponse, "STAFFHUB_SESSION");
        assertNotNull(sessionSetCookie, "Must issue STAFFHUB_SESSION cookie; Set-Cookie=" + allSetCookies);
        assertTrue(
                hasCookieAttribute(sessionSetCookie, "HttpOnly"),
                "STAFFHUB_SESSION cookie must include HttpOnly: " + sessionSetCookie);
        assertTrue(
                hasCookieAttribute(sessionSetCookie, "SameSite=Lax"),
                "STAFFHUB_SESSION cookie must include SameSite=Lax: " + sessionSetCookie);

        String cookieValue = extractCookieValue(sessionSetCookie);
        assertFalse(cookieValue.isBlank());
        // Spring Session DefaultCookieSerializer uses Base64 encoding by default
        String decodedCookieSessionId = tryBase64Decode(cookieValue);
        String sessionId = (decodedCookieSessionId != null && !decodedCookieSessionId.isBlank())
                ? decodedCookieSessionId
                : cookieValue;
        createdSessionIds.add(sessionId);

        // 4. 直接查詢真實 staffhub_test 資料庫的 SPRING_SESSION 與 SPRING_SESSION_ATTRIBUTES 確認持久化與 1800 秒逾時
        List<Map<String, Object>> sessionRows = jdbcTemplate.queryForList(
                "SELECT PRIMARY_ID, SESSION_ID, MAX_INACTIVE_INTERVAL, PRINCIPAL_NAME FROM SPRING_SESSION WHERE SESSION_ID = ?",
                sessionId);
        assertEquals(1, sessionRows.size(), "SPRING_SESSION must contain exactly 1 row for sessionId=" + sessionId);
        Number maxInactiveInterval = (Number) sessionRows.get(0).get("max_inactive_interval");
        assertNotNull(maxInactiveInterval);
        assertEquals(1800, maxInactiveInterval.intValue(), "Session timeout must be 30m (1800 seconds)");
        assertEquals(QA_USERNAME, sessionRows.get(0).get("principal_name"));

        String primaryId = (String) sessionRows.get(0).get("primary_id");
        List<String> attributeNames = jdbcTemplate.queryForList(
                "SELECT ATTRIBUTE_NAME FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID = ?",
                String.class,
                primaryId);
        assertTrue(
                attributeNames.contains("SPRING_SECURITY_CONTEXT"),
                "SPRING_SESSION_ATTRIBUTES must persist SPRING_SECURITY_CONTEXT");

        // 5. 持核發的 STAFFHUB_SESSION Cookie 再次呼叫受保護端點，確認可透過 JDBC Session 通過驗證
        HttpResponse<String> protectedResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/ok"))
                        .header("Cookie", "STAFFHUB_SESSION=" + cookieValue)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode protectedRoot = ApiEnvelopeAssertions.assertEnvelope(protectedResponse, 200, ApiStatus.SUCCESS);
        assertEquals("王小明", protectedRoot.get("data").get("name").asString());
    }

    /**
     * 驗證完整真實 Tomcat 鏈路下的安全與例外處理：未登入 401（絕不 302 轉導）、缺 CSRF 403、
     * 帶合法 CSRF 200、查無路由 404 與未預期例外 500 脫敏（不洩漏內部 SQL 或例外類別名稱）。
     */
    @Test
    @DisplayName("AC-10：真實 HTTP 端對端驗證 401、CSRF 403/200、404 與 500 脫敏統一信封")
    void ac10_realHttpEndToEnd_verifiesSecurityAndExceptionHandlersOverFullTomcatChain() throws Exception {
        // 1. 未登入呼叫受保護端點 → 回傳 401（嚴禁 302 跳轉）
        HttpResponse<String> unauthResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/ok")).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertNotEquals(302, unauthResponse.statusCode());
        ApiEnvelopeAssertions.assertEnvelope(unauthResponse, 401, ApiStatus.UNAUTHORIZED);

        // 2. 取得 CSRF 並透過正式登入建立真實 Session
        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        String xsrfToken = extractCookieValue(findSetCookie(csrfResponse, "XSRF-TOKEN"));

        String loginBody = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(QA_USERNAME, dynamicInput);
        HttpResponse<String> loginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(loginResponse, 200, ApiStatus.SUCCESS);
        String sessionCookieValue = extractCookieValue(findSetCookie(loginResponse, "STAFFHUB_SESSION"));
        String decodedSessionId = tryBase64Decode(sessionCookieValue);
        createdSessionIds.add((decodedSessionId != null) ? decodedSessionId : sessionCookieValue);

        // 3. 已登入但未帶 CSRF Token 呼叫 POST → 遭攔截回傳 403 / "403"
        HttpResponse<String> noCsrfPost = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/mutate"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(noCsrfPost, 403, ApiStatus.FORBIDDEN);

        // 4. 已登入且帶完整 SPA CSRF（Cookie + Header）呼叫 POST → 放行回傳 200 / "00"
        HttpResponse<String> validCsrfPost = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/mutate"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue + "; XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(validCsrfPost, 200, ApiStatus.SUCCESS);

        // 5. 已登入呼叫不存在的 API 路徑 → 回傳 404 / "404"
        HttpResponse<String> notFoundRoute = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/non-existent-real-http"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(notFoundRoute, 404, ApiStatus.ENDPOINT_NOT_FOUND);

        // 6. 已登入觸發未預期系統例外 → 回傳 500 / "500" 且不洩漏 SQL 或例外名稱
        HttpResponse<String> serverError = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/unexpected-error"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(serverError, 500, ApiStatus.INTERNAL_ERROR);
        assertFalse(serverError.body().contains("SENSITIVE_SQL"));
        assertFalse(serverError.body().contains("IllegalStateException"));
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

    private String tryBase64Decode(String value) {
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
