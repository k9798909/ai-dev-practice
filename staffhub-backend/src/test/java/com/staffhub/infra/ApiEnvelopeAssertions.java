package com.staffhub.infra;

import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.web.TraceIdContext;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 整合測試共用之五欄位 {@code ApiResponse} 信封斷言工具（遵循 ADR-003）。
 */
public final class ApiEnvelopeAssertions {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ApiEnvelopeAssertions() {
    }

    /**
     * 斷言 MockMvc 回應符合 ADR-003 規範之 HTTP Status、{@code $.status}、{@code $.traceId} 與 {@code X-Trace-Id} Header。
     *
     * @param result             MockMvc 執行結果
     * @param expectedHttpStatus 預期 HTTP 狀態碼
     * @param expectedApiStatus  預期 API 狀態碼列舉
     * @return 解析後的 JSON 根節點
     * @throws Exception 讀取回應內容失敗時拋出
     */
    public static JsonNode assertEnvelope(MvcResult result, int expectedHttpStatus, ApiStatus expectedApiStatus)
            throws Exception {
        int actualHttpStatus = result.getResponse().getStatus();
        String contentType = result.getResponse().getContentType();
        String headerTraceId = result.getResponse().getHeader(TraceIdContext.HEADER_NAME);
        String body = result.getResponse().getContentAsString();
        return assertEnvelopeCommon(
                actualHttpStatus, contentType, headerTraceId, body, expectedHttpStatus, expectedApiStatus);
    }

    /**
     * 斷言真實 HTTP 回應符合 ADR-003 規範之 HTTP Status、{@code $.status}、{@code $.traceId} 與 {@code X-Trace-Id} Header。
     *
     * @param response           HTTP 用戶端回應
     * @param expectedHttpStatus 預期 HTTP 狀態碼
     * @param expectedApiStatus  預期 API 狀態碼列舉
     * @return 解析後的 JSON 根節點
     */
    public static JsonNode assertEnvelope(
            HttpResponse<String> response, int expectedHttpStatus, ApiStatus expectedApiStatus) {
        int actualHttpStatus = response.statusCode();
        String contentType = response.headers().firstValue("Content-Type").orElse(null);
        String headerTraceId =
                response.headers().firstValue(TraceIdContext.HEADER_NAME).orElse(null);
        String body = response.body();
        return assertEnvelopeCommon(
                actualHttpStatus, contentType, headerTraceId, body, expectedHttpStatus, expectedApiStatus);
    }

    private static JsonNode assertEnvelopeCommon(
            int actualHttpStatus,
            String contentType,
            String headerTraceId,
            String body,
            int expectedHttpStatus,
            ApiStatus expectedApiStatus) {
        assertEquals(expectedHttpStatus, actualHttpStatus, "HTTP status mismatch; body=" + body);
        assertNotNull(contentType, "Content-Type header must be present");
        assertTrue(
                contentType.toLowerCase().contains("application/json"),
                "Content-Type must be application/json, got: " + contentType);

        assertNotNull(headerTraceId, "Response header X-Trace-Id must not be null");
        assertFalse(headerTraceId.isBlank(), "Response header X-Trace-Id must not be blank");
        assertTrue(TraceIdContext.isValid(headerTraceId), "Response header X-Trace-Id is invalid: " + headerTraceId);

        assertNotNull(body, "Response body must not be null");
        JsonNode root = JSON_MAPPER.readTree(body);
        assertTrue(root.isObject(), "Response JSON root must be an object, got: " + body);

        // Strict 5-field ADR-003 envelope check (null fields must NOT be omitted)
        assertEquals(5, root.size(), "ApiResponse must contain exactly 5 fields, got: " + body);
        assertTrue(root.has("status"), "Missing field: status");
        assertTrue(root.has("message"), "Missing field: message");
        assertTrue(root.has("data"), "Missing field: data");
        assertTrue(root.has("errors"), "Missing field: errors");
        assertTrue(root.has("traceId"), "Missing field: traceId");

        assertEquals(
                expectedApiStatus.getCode(), root.get("status").asString(), "JSON $.status mismatch; body=" + body);
        assertFalse(root.get("message").isNull(), "JSON $.message must not be null");
        assertFalse(root.get("message").asString().isBlank(), "JSON $.message must not be blank");

        assertFalse(root.get("traceId").isNull(), "JSON $.traceId must not be null");
        String jsonTraceId = root.get("traceId").asString();
        assertFalse(jsonTraceId.isBlank(), "JSON $.traceId must not be blank");
        assertEquals(headerTraceId, jsonTraceId, "JSON $.traceId must equal X-Trace-Id header");

        if (expectedApiStatus != ApiStatus.SUCCESS) {
            assertTrue(root.get("data").isNull(), "JSON $.data must be null for non-00 status; body=" + body);
        }
        if (expectedApiStatus != ApiStatus.VALIDATION_ERROR) {
            assertTrue(root.get("errors").isNull(), "JSON $.errors must be null for non-02 status; body=" + body);
        } else {
            assertTrue(root.get("errors").isArray(), "JSON $.errors must be an array for status 02; body=" + body);
        }

        return root;
    }
}
