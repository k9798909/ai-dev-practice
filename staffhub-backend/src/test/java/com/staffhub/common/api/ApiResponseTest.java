package com.staffhub.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.staffhub.common.web.TraceIdContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiResponseTest {

    @AfterEach
    void tearDown() {
        TraceIdContext.clear();
    }

    @Test
    void okPopulatesSuccessEnvelopeWithCurrentTraceId() {
        TraceIdContext.set("trace-ok-12345678");

        ApiResponse<Map<String, Object>> response = ApiResponse.ok(Map.of("id", 1));

        assertEquals("00", response.status());
        assertEquals(ApiStatus.SUCCESS.getDefaultMessage(), response.message());
        assertEquals(Map.of("id", 1), response.data());
        assertNull(response.errors());
        assertEquals("trace-ok-12345678", response.traceId());
    }

    @Test
    void okWithCustomMessageUsesCustomMessageAndFallsBackWhenBlank() {
        TraceIdContext.set("trace-msg-12345678");

        ApiResponse<String> custom = ApiResponse.ok("建立成功", "payload");
        assertEquals("建立成功", custom.message());
        assertEquals("payload", custom.data());

        ApiResponse<String> blankFallback = ApiResponse.ok("   ", "payload");
        assertEquals(ApiStatus.SUCCESS.getDefaultMessage(), blankFallback.message());
    }

    @Test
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

    @Test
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

    @Test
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
