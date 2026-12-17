package com.staffhub.infra;

import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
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

/**
 * Spec-001 核心基礎設施 MockMvc 整合測試（覆蓋 AC-1 ～ AC-9 與密碼編碼器驗證）。
 *
 * <p>逐項驗證請求追蹤碼（{@code X-Trace-Id}）生成／沿用／防注入、五欄位 {@code ApiResponse} 信封、
 * 全域例外處理（{@code 01}／{@code 02}／{@code 03}／{@code 404}／{@code 500} 脫敏）、
 * 未登入 401（不 302 跳轉）、{@code @PreAuthorize} 403 與 SPA CSRF 防護。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CoreInfraProbeController.class)
@DisplayName("Spec-001 核心基礎設施（信封／TraceId／例外／安全）整合測試")
class CoreInfraMvcIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /**
     * 驗證 AC-1：請求未帶 {@code X-Trace-Id} 時，後端自動產生 UUID，
     * 並確保回應 Header、JSON {@code traceId} 與控制器 MDC 三處完全一致，且結束後清除 MDC。
     */
    @Test
    @DisplayName("AC-1：未帶 X-Trace-Id 時自動產生 UUID，且 Header／JSON／MDC 三處一致")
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

    /**
     * 驗證 AC-1：請求帶入 8～64 字元合法 {@code X-Trace-Id}（含上下邊界長度）時，後端原樣沿用並透傳。
     */
    @Test
    @DisplayName("AC-1：帶入合法 X-Trace-Id（含 8 與 64 字元邊界）時原樣沿用並透傳")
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

    /**
     * 驗證 AC-1 資安邊界：請求帶入長度不符、含非法字元或換行注入（Log Injection）的 {@code X-Trace-Id} 時，
     * 後端丟棄並改發全新 UUID。
     */
    @Test
    @DisplayName("AC-1 資安邊界：非法或含換行注入之 X-Trace-Id 一律丟棄並改發新 UUID")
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

    /**
     * 驗證 AC-2：拋出 {@code ResourceNotFoundException} 時回傳 HTTP 200 ＋ {@code status="01"}，
     * 且 {@code data} 與 {@code errors} 皆為 {@code null}。
     */
    @Test
    @DisplayName("AC-2：ResourceNotFoundException 回傳 HTTP 200 / status=01")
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

    /**
     * 驗證 AC-3：請求 Body 觸發 {@code @Valid} 驗證失敗時回傳 HTTP 200 ＋ {@code status="02"}，
     * 且 {@code errors} 陣列逐筆列出失敗欄位名稱與提示訊息。
     */
    @Test
    @DisplayName("AC-3：@Valid 請求主體驗證失敗回傳 HTTP 200 / status=02 與欄位錯誤陣列")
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

    /**
     * 驗證 AC-3 全覆蓋：缺少必要參數、路徑型別轉換失敗、方法級驗證、{@code ConstraintViolationException}、
     * 畸形 JSON、不支援的 HTTP Method 與不支援的 Content-Type，一律轉成 HTTP 200 ＋ {@code status="02"}，不誤落入 500。
     */
    @Test
    @DisplayName("AC-3：各類輸入參數與請求格式異常皆統一轉為 HTTP 200 / status=02（不落入 500）")
    void ac3_otherValidationExceptions_returnHttp200WithStatus02() throws Exception {
        // 1. 缺少必要查詢參數（MissingServletRequestParameterException）
        MvcResult missingParamResult = mockMvc.perform(
                        get("/api/test/missing-param").with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode missingParamRoot =
                ApiEnvelopeAssertions.assertEnvelope(missingParamResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(missingParamRoot.get("errors").isArray());
        assertEquals(
                "keyword", missingParamRoot.get("errors").get(0).get("field").asString());

        // 2. 路徑參數型別錯誤（MethodArgumentTypeMismatchException）
        MvcResult typeMismatchResult = mockMvc.perform(get("/api/test/type-mismatch/not-a-long")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode typeMismatchRoot =
                ApiEnvelopeAssertions.assertEnvelope(typeMismatchResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(typeMismatchRoot.get("errors").isArray());
        assertEquals("id", typeMismatchRoot.get("errors").get(0).get("field").asString());

        // 3. 方法級參數驗證失敗（HandlerMethodValidationException）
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

        // 4. 直接拋出 ConstraintViolationException
        MvcResult constraintViolationResult = mockMvc.perform(
                        get("/api/test/constraint-violation").with(user("emp1").roles("EMPLOYEE")))
                .andReturn();
        JsonNode constraintViolationRoot =
                ApiEnvelopeAssertions.assertEnvelope(constraintViolationResult, 200, ApiStatus.VALIDATION_ERROR);
        assertTrue(constraintViolationRoot.get("errors").isArray());
        assertTrue(constraintViolationRoot.get("errors").size() >= 2);

        // 5. 請求 Body 為無法解析的畸形 JSON（HttpMessageNotReadableException）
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

        // 6. 呼叫不支援的 HTTP Method（HttpRequestMethodNotSupportedException，不可誤回 500）
        MvcResult wrongMethodResult = mockMvc.perform(post("/api/test/ok")
                        .with(user("emp1").roles("EMPLOYEE"))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andReturn();
        JsonNode wrongMethodRoot =
                ApiEnvelopeAssertions.assertEnvelope(wrongMethodResult, 200, ApiStatus.VALIDATION_ERROR);
        assertEquals("method", wrongMethodRoot.get("errors").get(0).get("field").asString());

        // 7. 傳送不支援的 Content-Type（HttpMediaTypeNotSupportedException，不可誤回 500）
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

    /**
     * 驗證 AC-4：拋出 {@code BusinessException} 時回傳 HTTP 200 ＋ {@code status="03"} 與業務提示訊息。
     */
    @Test
    @DisplayName("AC-4：BusinessException 回傳 HTTP 200 / status=03 與業務提示訊息")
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

    /**
     * 驗證 AC-5：未登入存取受保護 API 時回傳真實 HTTP 401 ＋ {@code status="401"} JSON 信封，
     * 嚴禁回傳 302 跳轉至表單登入頁。
     */
    @Test
    @DisplayName("AC-5：未登入存取受保護端點回傳 HTTP 401 JSON 信封（絕不 302 跳轉）")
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

    /**
     * 驗證 AC-5（Deny by Default）：未登入呼叫不存在的 API 路徑時，先由安全層統一攔截回 401，不洩漏路由是否存在。
     */
    @Test
    @DisplayName("AC-5：未登入存取不存在路由時統一回傳 HTTP 401（預設拒絕、不洩漏路由）")
    void ac5_unauthenticatedAccessToNonExistentEndpoint_returnsHttp401WithTraceId() throws Exception {
        MvcResult result =
                mockMvc.perform(get("/api/test/non-existent-path-unauth")).andReturn();

        assertNotEquals(302, result.getResponse().getStatus());
        ApiEnvelopeAssertions.assertEnvelope(result, 401, ApiStatus.UNAUTHORIZED);
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證 AC-6：一般員工呼叫需 {@code ADMIN} 角色之端點時，由 {@code @PreAuthorize} 攔截回傳 HTTP 403 ＋ {@code status="403"}。
     */
    @Test
    @DisplayName("AC-6：角色權限不足呼叫 @PreAuthorize 端點時回傳 HTTP 403 / status=403")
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

    /**
     * 驗證 AC-6：具備 {@code ADMIN} 角色者呼叫同一 {@code @PreAuthorize} 端點時正常放行回傳 HTTP 200 ＋ {@code status="00"}。
     */
    @Test
    @DisplayName("AC-6：具備 ADMIN 角色者呼叫 @PreAuthorize 端點正常放行（HTTP 200）")
    void ac6_sufficientRoleOnPreAuthorize_returnsHttp200WithStatus00() throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/test/admin-only").with(user("admin1").roles("ADMIN")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 200, ApiStatus.SUCCESS);
        assertEquals("管理員專區", root.get("data").get("name").asString());
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證 AC-7：{@code GET /api/auth/csrf} 免登入即可呼叫，並核發非 HttpOnly、帶 {@code SameSite=Lax} 的 {@code XSRF-TOKEN} Cookie。
     */
    @Test
    @DisplayName("AC-7：GET /api/auth/csrf 免登入即可存取並核發非 HttpOnly、SameSite=Lax 之 XSRF-TOKEN Cookie")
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

    /**
     * 驗證 AC-7：已登入呼叫變更類 POST 端點但未帶 {@code X-XSRF-TOKEN} Header 時，遭 CSRF 防護攔截回傳 HTTP 403。
     */
    @Test
    @DisplayName("AC-7：已登入發送 POST 但缺 CSRF Header 時遭攔截回傳 HTTP 403")
    void ac7_authenticatedPostWithoutCsrfHeader_returnsHttp403WithStatus403() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/test/mutate")
                        .header(TraceIdContext.HEADER_NAME, "ac7-nocsrf-trace-001")
                        .with(user("emp1").roles("EMPLOYEE")))
                .andReturn();

        JsonNode root = ApiEnvelopeAssertions.assertEnvelope(result, 403, ApiStatus.FORBIDDEN);
        assertEquals("ac7-nocsrf-trace-001", root.get("traceId").asString());
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證 AC-7：已登入發送 POST 但攜帶偽造／不符之 {@code X-XSRF-TOKEN} Header 時，遭 CSRF 防護攔截回傳 HTTP 403。
     */
    @Test
    @DisplayName("AC-7：已登入發送 POST 但攜帶無效 CSRF Token 時遭攔截回傳 HTTP 403")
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

    /**
     * 驗證 AC-7：已登入且同時攜帶合法 {@code XSRF-TOKEN} Cookie 與一致 {@code X-XSRF-TOKEN} Header 呼叫 POST 時成功放行（200）。
     */
    @Test
    @DisplayName("AC-7：已登入且攜帶合法 SPA CSRF Cookie 與 Header 發送 POST 成功放行（200）")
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

    /**
     * 驗證 AC-8：已登入使用者呼叫不存在的 API 路徑時，回傳真實 HTTP 404 ＋ {@code status="404"} 統一信封。
     */
    @Test
    @DisplayName("AC-8：已登入存取不存在的 API 路由時回傳 HTTP 404 / status=404 統一信封")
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

    /**
     * 驗證 AC-9（500 脫敏）：發生未預期系統例外時回傳 HTTP 500 ＋ {@code status="500"} 通用錯誤訊息，
     * 並嚴格確認回應內文絕不洩漏 SQL、個資、內部 IP、例外類別名稱或套件路徑。
     */
    @Test
    @DisplayName("AC-9：未預期系統例外回傳 HTTP 500 / status=500 通用訊息且絕不洩漏內部敏感資訊")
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

    /**
     * 驗證 {@code SecurityConfig} 註冊之密碼編碼器為 {@link BCryptPasswordEncoder}，
     * 能正確產生 BCrypt 雜湊並通過正負向比對。
     */
    @Test
    @DisplayName("SecurityConfig 註冊 BCryptPasswordEncoder 且正負向密碼比對正確")
    void securityConfig_providesBcryptPasswordEncoder() {
        assertInstanceOf(BCryptPasswordEncoder.class, passwordEncoder);
        String raw = UUID.randomUUID().toString();
        String encoded = passwordEncoder.encode(raw);
        assertNotEquals(raw, encoded);
        assertTrue(encoded.startsWith("$2a$") || encoded.startsWith("$2b$") || encoded.startsWith("$2y$"));
        assertTrue(passwordEncoder.matches(raw, encoded));
        assertFalse(passwordEncoder.matches(UUID.randomUUID().toString(), encoded));
    }

    private Cookie fetchXsrfCookie() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf")).andReturn();
        ApiEnvelopeAssertions.assertEnvelope(csrfResult, 200, ApiStatus.SUCCESS);
        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "XSRF-TOKEN cookie must be issued by GET /api/auth/csrf");
        return xsrfCookie;
    }
}
