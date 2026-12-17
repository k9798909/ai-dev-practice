package com.staffhub.common.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TraceIdFilter} 單元測試。
 *
 * <p>驗證過濾器優先權為最高、自動產生或沿用合法 {@code X-Trace-Id}、阻擋惡意換行 Header，
 * 以及請求完成或下游拋出例外時皆確實清理 MDC，避免執行緒池跨請求污染。
 */
@DisplayName("TraceIdFilter 請求追蹤過濾器單元測試")
class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    void tearDown() {
        TraceIdContext.clear();
    }

    /**
     * 驗證 {@link TraceIdFilter} 優先權為 {@link Ordered#HIGHEST_PRECEDENCE}，確保早於 Spring Security 執行。
     */
    @Test
    @DisplayName("過濾器優先權為 HIGHEST_PRECEDENCE（早於安全過濾鏈執行）")
    void filterHasHighestPrecedence() {
        assertEquals(Ordered.HIGHEST_PRECEDENCE, filter.getOrder());
    }

    /**
     * 驗證請求未帶 {@code X-Trace-Id} 時，過濾器自動產生 UUID 寫入 MDC 與回應標頭，並在請求結束後清除 MDC。
     */
    @Test
    @DisplayName("請求未帶 X-Trace-Id 時自動產生 UUID、回寫標頭並於結束後清理 MDC")
    void generatesUuidWhenRequestHeaderIsMissingAndClearsContextAfterward() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedTraceId = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedTraceId.set(TraceIdContext.current());

        filter.doFilter(request, response, chain);

        String traceId = observedTraceId.get();
        assertNotNull(traceId);
        assertTrue(TraceIdContext.isValid(traceId));
        assertEquals(traceId, UUID.fromString(traceId).toString());
        assertEquals(traceId, response.getHeader(TraceIdContext.HEADER_NAME));
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證請求帶入合法 {@code X-Trace-Id} 時，過濾器會原樣沿用並透傳至回應標頭。
     */
    @Test
    @DisplayName("請求帶入合法 X-Trace-Id 時原樣沿用並透傳至回應標頭")
    void preservesValidIncomingTraceIdHeader() throws Exception {
        String incoming = "client-trace-2026-01";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdContext.HEADER_NAME, incoming);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedTraceId = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedTraceId.set(TraceIdContext.current());

        filter.doFilter(request, response, chain);

        assertEquals(incoming, observedTraceId.get());
        assertEquals(incoming, response.getHeader(TraceIdContext.HEADER_NAME));
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證請求帶入含 {@code \r\n} 的惡意 {@code X-Trace-Id} 時，過濾器會丟棄並改發全新 UUID 以防日誌偽造。
     */
    @Test
    @DisplayName("請求帶入含換行之惡意 X-Trace-Id 時丟棄並改發新 UUID（防 Log Injection）")
    void replacesInvalidIncomingTraceIdHeaderToPreventLogInjection() throws Exception {
        String malicious = "trace-1234\r\nINFO forged";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdContext.HEADER_NAME, malicious);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedTraceId = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedTraceId.set(TraceIdContext.current());

        filter.doFilter(request, response, chain);

        String traceId = observedTraceId.get();
        assertNotNull(traceId);
        assertNotEquals(malicious, traceId);
        assertTrue(TraceIdContext.isValid(traceId));
        assertEquals(traceId, UUID.fromString(traceId).toString());
        assertEquals(traceId, response.getHeader(TraceIdContext.HEADER_NAME));
        assertNull(TraceIdContext.current());
    }

    /**
     * 驗證下游 Filter／Controller 拋出未預期例外時，{@code finally} 區塊仍確實清除 MDC 避免污染執行緒池。
     */
    @Test
    @DisplayName("下游拋出例外時仍透過 finally 確實清除 MDC，避免污染執行緒池")
    void clearsTraceIdContextEvenWhenDownstreamFilterThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdContext.HEADER_NAME, "error-case-12345678");
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain failingChain = (req, res) -> {
            assertEquals("error-case-12345678", TraceIdContext.current());
            throw new IllegalStateException("Simulated failure");
        };

        assertThrows(IllegalStateException.class, () -> filter.doFilter(request, response, failingChain));
        assertNull(TraceIdContext.current());
        assertEquals("error-case-12345678", response.getHeader(TraceIdContext.HEADER_NAME));
    }
}
