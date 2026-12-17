package com.staffhub.common.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TraceIdContext} 單元測試。
 *
 * <p>驗證 {@code X-Trace-Id} 格式白名單（防 Log Forging 換行注入）、不合法值自動改發 UUID，
 * 以及 SLF4J MDC 僅管理 {@code traceId} 鍵而不誤清其他 MDC 資訊。
 */
@DisplayName("TraceIdContext 格式驗證與 MDC 管理單元測試")
class TraceIdContextTest {

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    /**
     * 驗證合法長度（8～64 碼）與允許字元（英數字與連字號、UUID）皆通過白名單檢核。
     */
    @Test
    @DisplayName("isValid() 接受 8～64 字元之英數字、連字號與 UUID")
    void isValidAcceptsAllowedCharactersAndLengthBounds() {
        assertTrue(TraceIdContext.isValid("12345678"));
        assertTrue(TraceIdContext.isValid("a".repeat(64)));
        assertTrue(TraceIdContext.isValid(UUID.randomUUID().toString()));
        assertTrue(TraceIdContext.isValid("Trace-Id-2026-AZaz09"));
    }

    /**
     * 驗證過短、過長、含底線／空白或換行字元（Log Injection 攻擊）皆被白名單拒絕。
     */
    @Test
    @DisplayName("isValid() 拒絕長度不符、非法字元與含換行之 Log Injection 偽造字串")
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

    /**
     * 驗證 {@link TraceIdContext#resolveOrGenerate(String)} 會沿用合法外部追蹤碼，
     * 並在缺漏或偵測到惡意換行注入時改為自動產生新 UUID。
     */
    @Test
    @DisplayName("resolveOrGenerate() 沿用合法追蹤碼，遇缺漏或非法輸入則改發新 UUID")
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

    /**
     * 驗證 {@link TraceIdContext#set(String)} 與 {@link TraceIdContext#clear()} 僅寫入／清除 {@code traceId}，
     * 不會誤刪同一執行緒 MDC 中的其他自訂鍵值。
     */
    @Test
    @DisplayName("set/clear 僅操作 traceId 鍵值，保留同執行緒 MDC 的其他欄位")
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
