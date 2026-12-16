package com.staffhub.infra;

import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(CoreInfraProbeController.class)
class SpringSessionJdbcIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient httpClient =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private final List<String> createdSessionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestSessions() {
        for (String sessionId : createdSessionIds) {
            jdbcTemplate.update(
                    "DELETE FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID IN (SELECT PRIMARY_ID FROM SPRING_SESSION WHERE SESSION_ID = ?)",
                    sessionId);
            jdbcTemplate.update("DELETE FROM SPRING_SESSION WHERE SESSION_ID = ?", sessionId);
        }
        createdSessionIds.clear();
    }

    @Test
    void ac10_realHttpSessionCreation_setsStaffhubSessionCookieWithSecurityAttributesAndPersistsToPostgres()
            throws Exception {
        // 1. Fetch CSRF token via real HTTP (unauthenticated whitelist endpoint)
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

        // 2. Trigger real session creation via POST /api/auth/login (passes through TraceIdFilter ->
        // SessionRepositoryFilter -> SecurityFilterChain)
        HttpResponse<String> loginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .header(TraceIdContext.HEADER_NAME, "ac10-session-trace-001")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode loginRoot = ApiEnvelopeAssertions.assertEnvelope(loginResponse, 200, ApiStatus.SUCCESS);
        assertEquals("ac10-session-trace-001", loginRoot.get("traceId").asString());

        String sessionId = loginRoot.get("data").get("sessionId").asString();
        assertNotNull(sessionId);
        assertFalse(sessionId.isBlank());
        createdSessionIds.add(sessionId);

        // 3. Verify Set-Cookie header: STAFFHUB_SESSION (not JSESSIONID), HttpOnly, SameSite=Lax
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
        assertTrue(
                sessionId.equals(cookieValue) || sessionId.equals(decodedCookieSessionId),
                "STAFFHUB_SESSION cookie value must match persisted sessionId; cookieValue=" + cookieValue
                        + ", decoded=" + decodedCookieSessionId + ", sessionId=" + sessionId);

        // 4. Directly query real staffhub_test PostgreSQL SPRING_SESSION & SPRING_SESSION_ATTRIBUTES tables
        List<Map<String, Object>> sessionRows = jdbcTemplate.queryForList(
                "SELECT PRIMARY_ID, SESSION_ID, MAX_INACTIVE_INTERVAL FROM SPRING_SESSION WHERE SESSION_ID = ?",
                sessionId);
        assertEquals(1, sessionRows.size(), "SPRING_SESSION must contain exactly 1 row for sessionId=" + sessionId);
        Number maxInactiveInterval = (Number) sessionRows.get(0).get("max_inactive_interval");
        assertNotNull(maxInactiveInterval);
        assertEquals(1800, maxInactiveInterval.intValue(), "Session timeout must be 30m (1800 seconds)");

        String primaryId = (String) sessionRows.get(0).get("primary_id");
        List<String> attributeNames = jdbcTemplate.queryForList(
                "SELECT ATTRIBUTE_NAME FROM SPRING_SESSION_ATTRIBUTES WHERE SESSION_PRIMARY_ID = ?",
                String.class,
                primaryId);
        assertTrue(attributeNames.contains("probeMarker"), "SPRING_SESSION_ATTRIBUTES must persist custom attribute");
        assertTrue(
                attributeNames.contains("SPRING_SECURITY_CONTEXT"),
                "SPRING_SESSION_ATTRIBUTES must persist SPRING_SECURITY_CONTEXT");

        // 5. Verify subsequent real HTTP request carrying STAFFHUB_SESSION cookie authenticates via JDBC session
        HttpResponse<String> protectedResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/ok"))
                        .header("Cookie", "STAFFHUB_SESSION=" + cookieValue)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode protectedRoot = ApiEnvelopeAssertions.assertEnvelope(protectedResponse, 200, ApiStatus.SUCCESS);
        assertEquals("王小明", protectedRoot.get("data").get("name").asString());
    }

    @Test
    void ac10_realHttpEndToEnd_verifiesSecurityAndExceptionHandlersOverFullTomcatChain() throws Exception {
        // Unauthenticated -> 401 (never 302)
        HttpResponse<String> unauthResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/ok")).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertNotEquals(302, unauthResponse.statusCode());
        ApiEnvelopeAssertions.assertEnvelope(unauthResponse, 401, ApiStatus.UNAUTHORIZED);

        // Establish real session via CSRF + login
        HttpResponse<String> csrfResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
        String xsrfToken = extractCookieValue(findSetCookie(csrfResponse, "XSRF-TOKEN"));

        HttpResponse<String> loginResponse = httpClient.send(
                HttpRequest.newBuilder(uri("/api/auth/login"))
                        .header("Cookie", "XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode loginRoot = ApiEnvelopeAssertions.assertEnvelope(loginResponse, 200, ApiStatus.SUCCESS);
        createdSessionIds.add(loginRoot.get("data").get("sessionId").asString());
        String sessionCookieValue = extractCookieValue(findSetCookie(loginResponse, "STAFFHUB_SESSION"));

        // Authenticated POST without CSRF -> 403 / "403"
        HttpResponse<String> noCsrfPost = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/mutate"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(noCsrfPost, 403, ApiStatus.FORBIDDEN);

        // Authenticated POST with SPA CSRF -> 200 / "00"
        HttpResponse<String> validCsrfPost = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/mutate"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue + "; XSRF-TOKEN=" + xsrfToken)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(validCsrfPost, 200, ApiStatus.SUCCESS);

        // Authenticated unknown route -> 404 / "404"
        HttpResponse<String> notFoundRoute = httpClient.send(
                HttpRequest.newBuilder(uri("/api/test/non-existent-real-http"))
                        .header("Cookie", "STAFFHUB_SESSION=" + sessionCookieValue)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        ApiEnvelopeAssertions.assertEnvelope(notFoundRoute, 404, ApiStatus.ENDPOINT_NOT_FOUND);

        // Authenticated unexpected error -> 500 / "500" sanitized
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
