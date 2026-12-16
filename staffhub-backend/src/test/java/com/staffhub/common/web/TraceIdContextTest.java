package com.staffhub.common.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceIdContextTest {

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void isValidAcceptsAllowedCharactersAndLengthBounds() {
        assertTrue(TraceIdContext.isValid("12345678"));
        assertTrue(TraceIdContext.isValid("a".repeat(64)));
        assertTrue(TraceIdContext.isValid(UUID.randomUUID().toString()));
        assertTrue(TraceIdContext.isValid("Trace-Id-2026-AZaz09"));
    }

    @Test
    void isValidRejectsInvalidLengthCharactersAndLogInjection() {
        assertFalse(TraceIdContext.isValid(null));
        assertFalse(TraceIdContext.isValid(""));
        assertFalse(TraceIdContext.isValid("        "));
        assertFalse(TraceIdContext.isValid("1234567"));
        assertFalse(TraceIdContext.isValid("a".repeat(65)));
        assertFalse(TraceIdContext.isValid("trace_id_1234"));
        assertFalse(TraceIdContext.isValid("trace id 1234"));
        assertFalse(TraceIdContext.isValid("valid1234\n"));
        assertFalse(TraceIdContext.isValid("valid1234\r\n"));
        assertFalse(TraceIdContext.isValid("valid1234\nFAKE_LOG_LINE"));
    }

    @Test
    void resolveOrGeneratePreservesValidTraceIdAndReplacesInvalidOne() {
        String valid = "req-trace-12345678";
        assertEquals(valid, TraceIdContext.resolveOrGenerate(valid));

        String fromNull = TraceIdContext.resolveOrGenerate(null);
        assertNotNull(fromNull);
        assertTrue(TraceIdContext.isValid(fromNull));
        assertEquals(fromNull, UUID.fromString(fromNull).toString());

        String injected = "req-12345678\nforged";
        String fromInvalid = TraceIdContext.resolveOrGenerate(injected);
        assertNotEquals(injected, fromInvalid);
        assertTrue(TraceIdContext.isValid(fromInvalid));
        assertEquals(fromInvalid, UUID.fromString(fromInvalid).toString());
    }

    @Test
    void setCurrentAndClearManageOnlyTraceIdMdcKey() {
        MDC.put("otherKey", "keep-me");
        TraceIdContext.set("trace-abc-12345");

        assertEquals("trace-abc-12345", TraceIdContext.current());
        assertEquals("trace-abc-12345", MDC.get(TraceIdContext.MDC_KEY));

        TraceIdContext.clear();

        assertNull(TraceIdContext.current());
        assertNull(MDC.get(TraceIdContext.MDC_KEY));
        assertEquals("keep-me", MDC.get("otherKey"));
    }
}
