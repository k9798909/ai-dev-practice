package com.staffhub.config;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CsrfCookieFilter} 端對端安全整合測試。
 *
 * <p>啟動真實隨機埠 Tomcat 並連線本機 PostgreSQL 測試庫（{@code staffhub_test}），
 * 驗證掛載 {@link CsrfCookieFilter} 後，已登入使用者僅憑 {@code STAFFHUB_SESSION} 呼叫一般查詢端點
 * （{@code GET /api/auth/me}）即可自動於 {@code Set-Cookie} 取得最新 {@code XSRF-TOKEN} Cookie，
 * 並可直接以該 Token 呼叫 {@code POST /api/auth/logout} 而不需再次手動呼叫 {@code GET /api/auth/csrf}；
 * 同時確保原本未登入首次握手端點 {@code GET /api/auth/csrf} 維持正常運作。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("CsrfCookieFilter 自動下發 XSRF-TOKEN Cookie 整合測試")
class CsrfCookieFilterIntegrationTest {

    /**
     * 執行期動態產生的隨機測試密碼（純 UUID，嚴禁硬編碼任何靜態密碼字面量）。
     */
    private final String dynamicPassword = UUID.randomUUID().toString();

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

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();
    private final List<String> createdSessionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestData() {
        for (String sessionId : createdSessionIds) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN "
                            + "(SELECT PRIMARY_ID FROM SPRING_SESSION WHERE SESSION_ID = ?)",
                    sessionId);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE SESSION_ID = ?", sessionId);
        }
        createdSessionIds.clear();

        for (String username : createdUsernames) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN "
                            + "(SELECT PRIMARY_ID FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?)",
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
     * 驗證已登入使用者僅攜帶 {@code STAFFHUB_SESSION}（刻意不帶舊 {@code XSRF-TOKEN} Cookie）呼叫
     * {@code GET /api/auth/me} 時，{@link CsrfCookieFilter} 會自動下發非 {@code HttpOnly} 且帶
     * {@code SameSite=Lax} 的 {@code XSRF-TOKEN} Cookie；隨後直接將該 Token 帶入 {@code Cookie} 與
     * {@code X-XSRF-TOKEN} Header（不重打 {@code GET /api/auth/csrf}）即可成功登出，且原 Session 立即失效回傳 401。
     */
    @Test
    @DisplayName("登入後僅憑 STAFFHUB_SESSION 呼叫 /api/auth/me 自動下發 XSRF-TOKEN，且可直接用於登出並作廢 Session")
    void getMeWithoutXsrfCookie_automaticallyIssuesXsrfCookieThatEnablesLogoutAndInvalidatesSession() throws Exception {
        String username = "csrf-filter-user-" + UUID.randomUUID().toString().substring(0, 8);
        createActiveEmployee(username, dynamicPassword);

        // 1. 首次握手取得 CSRF Token 並執行登入取得 STAFFHUB_SESSION
        String initialXsrfToken = fetchXsrfToken("csrf-filter-init-001");
        String loginBody = """
                {
                    "username": "%s",
                    "password": "%s"
                }
                """.formatted(username, dynamicPassword);
        HttpResponse<String> loginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + initialXsrfToken)
                        .header("X-XSRF-TOKEN", initialXsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "csrf-filter-login-001")
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode loginRoot = ApiEnvelopeAssertions.assertEnvelope(loginResponse, 200, ApiStatus.SUCCESS);
        assertEquals("csrf-filter-login-001", loginRoot.get("traceId").asString());

        String sessionSetCookie = findSetCookie(loginResponse, "STAFFHUB_SESSION");
        assertNotNull(sessionSetCookie, "Login response must issue STAFFHUB_SESSION cookie");
        String sessionCookieValue = extractCookieValue(sessionSetCookie);
        String sessionId = decodeSessionId(sessionCookieValue);
        createdSessionIds.add(sessionId);
        assertEquals(1, countSessionsById(sessionId));

        // 2. 模擬登入後僅攜帶 STAFFHUB_SESSION（不攜帶先前 XSRF-TOKEN Cookie）呼叫 GET /api/auth/me
        HttpResponse<String> meResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/me"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .header(TraceIdContext.HEADER_NAME, "csrf-filter-me-001")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode meRoot = ApiEnvelopeAssertions.assertEnvelope(meResponse, 200, ApiStatus.SUCCESS);
        assertEquals("csrf-filter-me-001", meRoot.get("traceId").asString());
        assertEquals(username, meRoot.get("data").get("username").asString());

        // 驗證 CsrfCookieFilter 已於 Set-Cookie 自動下發最新 XSRF-TOKEN（非 HttpOnly、SameSite=Lax）
        String refreshedXsrfSetCookie = findSetCookie(meResponse, "XSRF-TOKEN");
        assertNotNull(
                refreshedXsrfSetCookie,
                "GET /api/auth/me without XSRF-TOKEN cookie must automatically emit XSRF-TOKEN via CsrfCookieFilter");
        assertFalse(
                hasCookieAttribute(refreshedXsrfSetCookie, "HttpOnly"),
                "XSRF-TOKEN cookie must NOT be HttpOnly: " + refreshedXsrfSetCookie);
        assertTrue(
                hasCookieAttribute(refreshedXsrfSetCookie, "SameSite=Lax"),
                "XSRF-TOKEN cookie must include SameSite=Lax: " + refreshedXsrfSetCookie);
        String refreshedXsrfToken = extractCookieValue(refreshedXsrfSetCookie);
        assertFalse(refreshedXsrfToken.isBlank(), "Refreshed XSRF-TOKEN value must not be blank");

        // 3. 直接將 GET /api/auth/me 下發的 XSRF-TOKEN 帶入 Cookie 與 X-XSRF-TOKEN Header 登出（不重打 GET /api/auth/csrf）
        HttpResponse<String> logoutResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/logout"))
                        .header(
                                "Cookie",
                                "STAFFHUB_SESSION=" + sessionCookieValue + "; XSRF-TOKEN=" + refreshedXsrfToken)
                        .header("X-XSRF-TOKEN", refreshedXsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "csrf-filter-logout-01")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode logoutRoot = ApiEnvelopeAssertions.assertEnvelope(logoutResponse, 200, ApiStatus.SUCCESS);
        assertEquals("csrf-filter-logout-01", logoutRoot.get("traceId").asString());
        assertTrue(logoutRoot.get("data").isNull(), "Logout response data must be null");
        assertEquals(0, countSessionsById(sessionId), "SPRING_SESSION row must be deleted after logout");

        // 4. 登出後以原 STAFFHUB_SESSION 再次呼叫 GET /api/auth/me，必須立即回傳 HTTP 401
        HttpResponse<String> postLogoutMeResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/me"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .header(TraceIdContext.HEADER_NAME, "csrf-filter-post-001")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode postLogoutMeRoot =
                ApiEnvelopeAssertions.assertEnvelope(postLogoutMeResponse, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("csrf-filter-post-001", postLogoutMeRoot.get("traceId").asString());
    }

    /**
     * 驗證掛載 {@link CsrfCookieFilter} 後，原本供未登入首次握手使用的 {@code GET /api/auth/csrf}
     * 仍正常回傳 HTTP 200／{@code status="00"}／{@code data=null}，下發非 {@code HttpOnly} 且帶
     * {@code SameSite=Lax} 的 {@code XSRF-TOKEN} Cookie，且不建立任何匿名 {@code SPRING_SESSION}。
     */
    @Test
    @DisplayName("未登入首次握手端點 GET /api/auth/csrf 維持正常下發 XSRF-TOKEN Cookie 且不建 Session")
    void unauthenticatedCsrfEndpoint_stillIssuesNonHttpOnlySameSiteLaxXsrfCookieWithoutSession() throws Exception {
        int beforeSessionCount = countAllSessions();

        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf"))
                        .header(TraceIdContext.HEADER_NAME, "csrf-handshake-001")
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(csrfResponse, 200, ApiStatus.SUCCESS);
        assertEquals("csrf-handshake-001", root.get("traceId").asString());
        assertTrue(root.get("data").isNull(), "GET /api/auth/csrf response data must be null");

        String xsrfSetCookie = findSetCookie(csrfResponse, "XSRF-TOKEN");
        assertNotNull(xsrfSetCookie, "GET /api/auth/csrf must still issue XSRF-TOKEN cookie");
        assertFalse(
                hasCookieAttribute(xsrfSetCookie, "HttpOnly"),
                "XSRF-TOKEN cookie must NOT be HttpOnly: " + xsrfSetCookie);
        assertTrue(
                hasCookieAttribute(xsrfSetCookie, "SameSite=Lax"),
                "XSRF-TOKEN cookie must include SameSite=Lax: " + xsrfSetCookie);
        assertFalse(extractCookieValue(xsrfSetCookie).isBlank(), "XSRF-TOKEN value must not be blank");
        assertEquals(beforeSessionCount, countAllSessions(), "GET /api/auth/csrf must NOT create SPRING_SESSION rows");
    }

    private void createActiveEmployee(String username, String rawPassword) {
        UserRecord toInsert = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .status(UserStatus.ACTIVE)
                .build();
        userMapper.insertUser(toInsert);
        UserRecord user = userMapper.findById(toInsert.getId()).orElseThrow();
        createdUserIds.add(user.getId());
        createdUsernames.add(username);
        Long employeeRoleId = roleMapper.findIdByCode("EMPLOYEE").orElseThrow();
        userMapper.insertUserRole(user.getId(), employeeRoleId);
    }

    private String fetchXsrfToken(String traceId) throws Exception {
        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf"))
                        .header(TraceIdContext.HEADER_NAME, traceId)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(csrfResponse, 200, ApiStatus.SUCCESS);
        assertEquals(traceId, root.get("traceId").asString());
        return extractCookieValue(findSetCookie(csrfResponse, "XSRF-TOKEN"));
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
}
