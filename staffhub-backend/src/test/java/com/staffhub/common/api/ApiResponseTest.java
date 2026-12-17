package com.staffhub.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.staffhub.common.web.TraceIdContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ApiResponse} 統一五欄位 API 回應信封單元測試（遵循 ADR-003）。
 *
 * <p>驗證成功回應、錯誤回應、欄位驗證錯誤與 JSON 序列化在全域 {@code NON_NULL} 設定下仍強制保留完整五欄位。
 */
@DisplayName("ApiResponse 統一回應信封單元測試")
class ApiResponseTest {

    @AfterEach
    void tearDown() {
        TraceIdContext.clear();
    }

    /**
     * 驗證 {@link ApiResponse#ok(Object)} 自動帶入 {@code status="00"}、預設訊息與目前執行緒的 {@code traceId}。
     */
    @Test
    @DisplayName("ok() 正確填入 status=00、data 與目前 TraceId，且 errors 為 null")
    void okPopulatesSuccessEnvelopeWithCurrentTraceId() {
        TraceIdContext.set("trace-ok-12345678");

        ApiResponse<Map<String, Object>> response = ApiResponse.ok(Map.of("id", 1));

        assertEquals("00", response.status());
        assertEquals(ApiStatus.SUCCESS.getDefaultMessage(), response.message());
        assertEquals(Map.of("id", 1), response.data());
        assertNull(response.errors());
        assertEquals("trace-ok-12345678", response.traceId());
    }

    /**
     * 驗證 {@link ApiResponse#ok(String, Object)} 在提供自訂訊息時保留該訊息，若為空白則自動退回預設訊息。
     */
    @Test
    @DisplayName("ok(message, data) 支援自訂訊息，訊息為空白時退回預設成功訊息")
    void okWithCustomMessageUsesCustomMessageAndFallsBackWhenBlank() {
        TraceIdContext.set("trace-msg-12345678");

        ApiResponse<String> custom = ApiResponse.ok("建立成功", "payload");
        assertEquals("建立成功", custom.message());
        assertEquals("payload", custom.data());

        ApiResponse<String> blankFallback = ApiResponse.ok("   ", "payload");
        assertEquals(ApiStatus.SUCCESS.getDefaultMessage(), blankFallback.message());
    }

    /**
     * 驗證 {@link ApiResponse#error} 正確組裝業務／系統錯誤信封，
     * 且防呆攔截誤傳 {@code SUCCESS} 或 {@code VALIDATION_ERROR}（避免繞過 {@code validationError}）。
     */
    @Test
    @DisplayName("error() 正確組裝錯誤信封，並拒絕誤傳 SUCCESS 或 VALIDATION_ERROR")
    void errorPopulatesStatusEnvelopeAndRejectsSuccessStatus() {
        TraceIdContext.set("trace-err-12345678");

        ApiResponse<Void> notFound = ApiResponse.error(ApiStatus.NOT_FOUND, "查無員工編號 99");
        assertEquals("01", notFound.status());
        assertEquals("查無員工編號 99", notFound.message());
        assertNull(notFound.data());
        assertNull(notFound.errors());
        assertEquals("trace-err-12345678", notFound.traceId());

        ApiResponse<Void> defaultForbidden = ApiResponse.error(ApiStatus.FORBIDDEN);
        assertEquals("403", defaultForbidden.status());
        assertEquals(ApiStatus.FORBIDDEN.getDefaultMessage(), defaultForbidden.message());

        assertThrows(IllegalArgumentException.class, () -> ApiResponse.error(ApiStatus.SUCCESS, "invalid"));
        assertThrows(IllegalArgumentException.class, () -> ApiResponse.error(ApiStatus.VALIDATION_ERROR));
        assertThrows(IllegalArgumentException.class, () -> ApiResponse.error(ApiStatus.VALIDATION_ERROR, "invalid"));
    }

    /**
     * 驗證 {@link ApiResponse#validationError(List)} 正確組裝 {@code status="02"}、{@code data=null} 與欄位錯誤陣列。
     */
    @Test
    @DisplayName("validationError() 正確填入 status=02、errors 陣列與 null data")
    void validationErrorPopulatesErrorsListAndNullData() {
        TraceIdContext.set("trace-val-12345678");
        List<FieldErrorDetail> fieldErrors = List.of(new FieldErrorDetail("email", "Email 格式不正確"));

        ApiResponse<Void> response = ApiResponse.validationError(fieldErrors);

        assertEquals("02", response.status());
        assertEquals(ApiStatus.VALIDATION_ERROR.getDefaultMessage(), response.message());
        assertNull(response.data());
        assertEquals(fieldErrors, response.errors());
        assertEquals("trace-val-12345678", response.traceId());
    }

    /**
     * 驗證即便 Jackson 全域開啟 {@code Include.NON_NULL}，{@link ApiResponse} 序列化後仍固定輸出完整五個鍵值
     * （{@code status}／{@code message}／{@code data}／{@code errors}／{@code traceId}），不遺漏 null 欄位。
     */
    @Test
    @DisplayName("JSON 序列化在 NON_NULL 模式下仍強制保留完整五欄位（含 null 值）")
    void jsonSerializationAlwaysRetainsAllFiveFieldsIncludingNulls() {
        TraceIdContext.set("trace-json-12345678");
        JsonMapper strictNonNullMapper = JsonMapper.builder()
                .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
                .build();

        String okJson = strictNonNullMapper.writeValueAsString(ApiResponse.ok(null));
        JsonNode okNode = strictNonNullMapper.readTree(okJson);
        assertAllFiveFieldsPresent(okNode);
        assertEquals("00", okNode.get("status").asString());
        assertTrue(okNode.get("data").isNull());
        assertTrue(okNode.get("errors").isNull());
        assertEquals("trace-json-12345678", okNode.get("traceId").asString());

        String errJson = strictNonNullMapper.writeValueAsString(
                ApiResponse.validationError(List.of(new FieldErrorDetail("name", "不可為空"))));
        JsonNode errNode = strictNonNullMapper.readTree(errJson);
        assertAllFiveFieldsPresent(errNode);
        assertEquals("02", errNode.get("status").asString());
        assertTrue(errNode.get("data").isNull());
        assertTrue(errNode.get("errors").isArray());
        assertEquals("name", errNode.get("errors").get(0).get("field").asString());
    }

    private void assertAllFiveFieldsPresent(JsonNode node) {
        assertEquals(5, node.size());
        assertTrue(node.has("status"));
        assertTrue(node.has("message"));
        assertTrue(node.has("data"));
        assertTrue(node.has("errors"));
        assertTrue(node.has("traceId"));
    }
}
