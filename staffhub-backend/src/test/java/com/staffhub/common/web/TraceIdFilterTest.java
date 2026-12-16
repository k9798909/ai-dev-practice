package com.staffhub.common.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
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

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    void tearDown() {
        TraceIdContext.clear();
    }

    @Test
    void filterHasHighestPrecedence() {
        assertEquals(Ordered.HIGHEST_PRECEDENCE, filter.getOrder());
    }

    @Test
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

    @Test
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

    @Test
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

    @Test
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
