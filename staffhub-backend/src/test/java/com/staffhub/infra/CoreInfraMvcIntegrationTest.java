package com.staffhub.infra;

import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CoreInfraProbeController.class)
class CoreInfraMvcIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void ac1_successResponseWithoutTraceIdHeader_generatesUuidAndMatchesMdcAndHeader() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/ok").with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        String traceId = root.get("traceId").asString();
        assertEquals(traceId, UUID.fromString(traceId).toString(), "Generated traceId must be a valid UUID");

        JsonNode data = root.get("data");
        assertTrue(data.isObject(), "$.data must be a JSON object DTO");
        assertEquals(101L, data.get("id").asLong());
        assertEquals("王小明", data.get("name").asString());
        assertEquals(
                traceId,
                data.get("observedMdcTraceId").asString(),
                "MDC traceId inside controller must match response traceId");
        assertNull(TraceIdContext.current(), "TraceIdContext must be cleared after request completes");
    }

    @Test
    void ac1_successResponseWithValidTraceIdHeader_preservesIncomingTraceIdAcrossBounds() throws Exception {
        List<String> validTraceIds = List.of("12345678", "req-valid-trace-2026-001", "a".repeat(64));

        for (String incoming : validTraceIds) {
            MvcResult result = mockMvc.perform(get("/api/test/ok")
                            .header(TraceIdContext.HEADER_NAME, incoming)
                            .with(user("emp1").roles("EMPLOYEE")))
                    .andReturn();

            JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
            assertEquals(incoming, root.get("traceId").asString());
            assertEquals(incoming, result.getResponse().getHeader(TraceIdContext.HEADER_NAME));
            assertEquals(incoming, root.get("data").get("observedMdcTraceId").asString());
            assertNull(TraceIdContext.current());
        }
    }

    @Test
    void ac1_successResponseWithInvalidTraceIdHeaders_discardsAndRegeneratesUuid() throws Exception {
        List<String> invalidTraceIds = List.of(
                "1234567",
                "a".repeat(65),
                "trace_with_underscore",
                "trace with space",
                "trace!@#$1234",
                "valid1234\nINFO forged-log-line",
                "valid1234\r\nX-Injected: evil");

        for (String invalid : invalidTraceIds) {
            MvcResult result = mockMvc.perform(get("/api/test/ok")
                            .header(TraceIdContext.HEADER_NAME, invalid)
                            .with(user("emp1").roles("EMPLOYEE")))
                    .andReturn();

            JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
            String traceId = root.get("traceId").asString();
            assertNotEquals(invalid, traceId, "Invalid X-Trace-Id must be discarded: " + invalid);
            assertEquals(traceId, UUID.fromString(traceId).toString(), "Replacement traceId must be a valid UUID");
            assertEquals(traceId, root.get("data").get("observedMdcTraceId").asString());
            assertNull(TraceIdContext.current());
        }
    }

    @Test
    void ac2_resourceNotFoundException_returnsHttp200WithStatus01AndNullDataAndErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/not-found")
                        .header(TraceIdContext.HEADER_NAME, "ac2-notfound-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.NOT_FOUND);
        assertEquals("查無員工編號 999", root.get("message").asString());
        assertEquals("ac2-notfound-trace-001", root.get("traceId").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac3_validRequestBodyFailure_returnsHttp200WithStatus02AndFieldErrors() throws Exception {
        Cookie xsrfCookie = fetchXsrfCookie();

        MvcResult result = mockMvc.perform(post("/api/test/validate")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "name": "",
                                    "email": "not-an-email"
                                }
                                """))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.VALIDATION_ERROR);
        JsonNode errors = root.get("errors");
        assertTrue(errors.isArray(), "$.errors must be a JSON array for status 02");
        assertTrue(errors.size() >= 2, "$.errors must contain field errors for name and email");

        Map<String, String> fieldMessages = new HashMap<>();
        for (JsonNode errorNode : errors) {
            assertTrue(errorNode.has("field"), "Each error item must have field");
            assertTrue(errorNode.has("message"), "Each error item must have message");
            fieldMessages.put(
                    errorNode.get("field").asString(), errorNode.get("message").asString());
        }
        assertEquals("姓名不可為空", fieldMessages.get("name"));
        assertEquals("Email 格式不正確", fieldMessages.get("email"));
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac3_otherValidationExceptions_returnHttp200WithStatus02() throws Exception {
        // 1. MissingServletRequestParameterException
        MvcResult missingParamResult = mockMvc.perform(
                        get("/api/test/missing-param").with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode missingParamRoot =
                ApiEnvelopeAssertions.assertEnvelope(missingParamResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(missingParamRoot.get("errors").isArray());
        assertEquals(
                "keyword", missingParamRoot.get("errors").get(0).get("field").asString());

        // 2. MethodArgumentTypeMismatchException
        MvcResult typeMismatchResult = mockMvc.perform(get("/api/test/type-mismatch/not-a-long")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode typeMismatchRoot =
                ApiEnvelopeAssertions.assertEnvelope(typeMismatchResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(typeMismatchRoot.get("errors").isArray());
        assertEquals("id", typeMismatchRoot.get("errors").get(0).get("field").asString());

        // 3. HandlerMethodValidationException
        MvcResult methodValidationResult = mockMvc.perform(get("/api/test/method-validation")
                        .param("page", "0")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode methodValidationRoot =
                ApiEnvelopeAssertions.assertEnvelope(methodValidationResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(methodValidationRoot.get("errors").isArray());
        assertTrue(methodValidationRoot.get("errors").size() >= 1);
        assertEquals(
                "頁碼必須大於等於 1",
                methodValidationRoot.get("errors").get(0).get("message").asString());

        // 4. ConstraintViolationException
        MvcResult constraintViolationResult = mockMvc.perform(
                        get("/api/test/constraint-violation").with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode constraintViolationRoot =
                ApiEnvelopeAssertions.assertEnvelope(constraintViolationResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(constraintViolationRoot.get("errors").isArray());
        assertTrue(constraintViolationRoot.get("errors").size() >= 2);

        // 5. HttpMessageNotReadableException
        Cookie xsrfCookie = fetchXsrfCookie();
        MvcResult malformedJsonResult = mockMvc.perform(post("/api/test/validate")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ malformed json"))
                .andReturn();
        JsonNode malformedJsonRoot =
                ApiEnvelopeAssertions.assertEnvelope(malformedJsonResult, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals("body", malformedJsonRoot.get("errors").get(0).get("field").asString());

        // 6. HttpRequestMethodNotSupportedException (must NOT fall back to 500)
        MvcResult wrongMethodResult = mockMvc.perform(post("/api/test/ok")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andReturn();
        JsonNode wrongMethodRoot =
                ApiEnvelopeAssertions.assertEnvelope(wrongMethodResult, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals("method", wrongMethodRoot.get("errors").get(0).get("field").asString());

        // 7. HttpMediaTypeNotSupportedException (must NOT fall back to 500)
        MvcResult wrongMediaTypeResult = mockMvc.perform(post("/api/test/validate")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain text payload"))
                .andReturn();
        JsonNode wrongMediaTypeRoot =
                ApiEnvelopeAssertions.assertEnvelope(wrongMediaTypeResult, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals(
                "Content-Type",
                wrongMediaTypeRoot.get("errors").get(0).get("field").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac4_businessException_returnsHttp200WithStatus03AndNullDataAndErrors() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/business-error")
                        .header(TraceIdContext.HEADER_NAME, "ac4-business-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.BUSINESS_ERROR);
        assertEquals("特休餘額不足，無法送出申請", root.get("message").asString());
        assertEquals("ac4-business-trace-001", root.get("traceId").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac5_unauthenticatedAccessToProtectedEndpoint_returnsHttp401NotRedirectWithTraceId() throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/test/ok").header(TraceIdContext.HEADER_NAME, "ac5-unauth-trace-001"))
                .andReturn();

        assertNotEquals(302, result.getResponse().getStatus(), "Must NOT redirect to /login with 302");
        assertNull(result.getResponse().getHeader("Location"), "Must NOT include redirect Location header");
        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 401, ApiStatus.UNAUTHORIZED);
        assertEquals("ac5-unauth-trace-001", root.get("traceId").asString());
        assertEquals(
                ApiStatus.UNAUTHORIZED.getDefaultMessage(), root.get("message").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac5_unauthenticatedAccessToNonExistentEndpoint_returnsHttp401WithTraceId() throws Exception {
        MvcResult result =
                mockMvc.perform(get("/api/test/non-existent-path-unauth")).andReturn();

        assertNotEquals(302, result.getResponse().getStatus());
        ApiEnvelopeAssertions.assertEnvelope(result, 401, ApiStatus.UNAUTHORIZED);
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac6_insufficientRoleOnPreAuthorize_returnsHttp403WithStatus403AndTraceId() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/admin-only")
                        .header(TraceIdContext.HEADER_NAME, "ac6-forbidden-trace-01")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 403, ApiStatus.FORBIDDEN);
        assertEquals("ac6-forbidden-trace-01", root.get("traceId").asString());
        assertEquals(
                ApiStatus.FORBIDDEN.getDefaultMessage(), root.get("message").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac6_sufficientRoleOnPreAuthorize_returnsHttp200WithStatus00() throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/test/admin-only").with(user("admin1").roles("ADMIN")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        assertEquals("管理員專區", root.get("data").get("name").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac7_csrfEndpoint_accessibleWithoutLoginAndIssuesNonHttpOnlyXsrfCookie() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf")).andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        assertTrue(root.get("data").isNull(), "GET /api/auth/csrf must return ApiResponse.ok(null)");

        Cookie xsrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "GET /api/auth/csrf must issue XSRF-TOKEN cookie");
        assertNotNull(xsrfCookie.getValue());
        assertFalse(xsrfCookie.getValue().isBlank(), "XSRF-TOKEN cookie value must not be blank");
        assertFalse(xsrfCookie.isHttpOnly(), "XSRF-TOKEN cookie MUST NOT be HttpOnly so SPA can read it");
        assertEquals("Lax", xsrfCookie.getAttribute("SameSite"), "XSRF-TOKEN cookie must set SameSite=Lax");

        List<String> setCookieHeaders = result.getResponse().getHeaders("Set-Cookie");
        String xsrfSetCookie = setCookieHeaders.stream()
                .filter(h -> h.startsWith("XSRF-TOKEN="))
                .findFirst()
                .orElse(null);
        assertNotNull(xsrfSetCookie, "XSRF-TOKEN Set-Cookie header must be present");
        assertFalse(
                xsrfSetCookie.toLowerCase().contains("httponly"),
                "XSRF-TOKEN Set-Cookie header must not contain HttpOnly: " + xsrfSetCookie);
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac7_authenticatedPostWithoutCsrfHeader_returnsHttp403WithStatus403() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/test/mutate")
                        .header(TraceIdContext.HEADER_NAME, "ac7-nocsrf-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 403, ApiStatus.FORBIDDEN);
        assertEquals("ac7-nocsrf-trace-001", root.get("traceId").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac7_authenticatedPostWithInvalidCsrfHeader_returnsHttp403WithStatus403() throws Exception {
        Cookie xsrfCookie = fetchXsrfCookie();

        MvcResult result = mockMvc.perform(post("/api/test/mutate")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", "invalid-csrf-token-value"))
                .andReturn();

        ApiEnvelopeAssertions.assertEnvelope(result, 403, ApiStatus.FORBIDDEN);
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac7_authenticatedPostWithValidSpaCsrfToken_returnsHttp200WithStatus00() throws Exception {
        Cookie xsrfCookie = fetchXsrfCookie();

        MvcResult result = mockMvc.perform(post("/api/test/mutate")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        assertEquals("變更成功", root.get("data").get("name").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac8_authenticatedAccessToNonExistentEndpoint_returnsHttp404WithStatus404AndTraceId() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/does-not-exist-route")
                        .header(TraceIdContext.HEADER_NAME, "ac8-notfound-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 404, ApiStatus.ENDPOINT_NOT_FOUND);
        assertEquals("ac8-notfound-trace-001", root.get("traceId").asString());
        assertEquals(
                ApiStatus.ENDPOINT_NOT_FOUND.getDefaultMessage(),
                root.get("message").asString());
        assertNull(TraceIdContext.current());
    }

    @Test
    void ac9_unexpectedRuntimeException_returnsHttp500WithSanitizedMessageAndNoLeakage() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/test/unexpected-error")
                        .header(TraceIdContext.HEADER_NAME, "ac9-internal-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 500, ApiStatus.INTERNAL_ERROR);
        assertEquals("ac9-internal-trace-001", root.get("traceId").asString());
        assertEquals(
                ApiStatus.INTERNAL_ERROR.getDefaultMessage(),
                root.get("message").asString());

        String rawBody = result.getResponse().getContentAsString();
        List<String> forbiddenLeaks = List.of(
                "SENSITIVE_SQL",
                "password_hash",
                "A123456789",
                "10.0.0.55",
                "IllegalStateException",
                "RuntimeException",
                "com.staffhub",
                "java.lang");
        for (String leak : forbiddenLeaks) {
            assertFalse(
                    rawBody.contains(leak), "HTTP 500 body must NOT leak internal detail '" + leak + "': " + rawBody);
        }
        assertNull(TraceIdContext.current());
    }

    @Test
    void securityConfig_providesBcryptPasswordEncoder() {
        assertInstanceOf(BCryptPasswordEncoder.class, passwordEncoder);
        String raw = "StaffHub!2026";
        String encoded = passwordEncoder.encode(raw);
        assertNotEquals(raw, encoded);
        assertTrue(encoded.startsWith("$2a$") || encoded.startsWith("$2b$") || encoded.startsWith("$2y$"));
        assertTrue(passwordEncoder.matches(raw, encoded));
        assertFalse(passwordEncoder.matches("WrongPassword", encoded));
    }

    private Cookie fetchXsrfCookie() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf")).andReturn();
        ApiEnvelopeAssertions.assertEnvelope(csrfResult, 200, ApiStatus.SUCCESS);
        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "XSRF-TOKEN cookie must be issued by GET /api/auth/csrf");
        return xsrfCookie;
    }
}
