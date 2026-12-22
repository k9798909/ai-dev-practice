package com.staffhub.common.web;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 請求追蹤碼（Trace ID）上下文管理工具，以 SLF4J {@link MDC}（底層為 {@code ThreadLocal}）作為單一儲存來源。
 *
 * <p>負責白名單驗證外部傳入的 {@code X-Trace-Id}（防禦 CRLF Log Injection）、生成 UUID，以及維護執行緒生命週期清理。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TraceIdContext {

    /**
     * HTTP 請求與回應共用的追蹤碼 Header 名稱。
     */
    public static final String HEADER_NAME = "X-Trace-Id";

    /**
     * Logback MDC 儲存追蹤碼的鍵名。
     */
    public static final String MDC_KEY = "traceId";

    // 使用 \A 與 \z 而非 ^ / $，避免末尾附帶換行符 (\n / \r\n) 繞過驗證導致 Log Injection
    private static final Pattern TRACE_ID_PATTERN = Pattern.compile("\\A[a-zA-Z0-9-]{8,64}\\z");

    /**
     * 檢查候選追蹤碼是否符合白名單格式（僅允許英數字與連字號，長度 8 至 64）。
     *
     * @param candidate 待驗證的追蹤碼字串
     * @return 合法回傳 {@code true}，否則回傳 {@code false}
     */
    public static boolean isValid(String candidate) {
        return candidate != null && TRACE_ID_PATTERN.matcher(candidate).matches();
    }

    /**
     * 產生一組全新的隨機 UUID 追蹤碼。
     *
     * @return UUID 字串
     */
    public static String generate() {
        return UUID.randomUUID().toString();
    }

    /**
     * 若候選追蹤碼通過白名單驗證則沿用，否則重新產生一組 UUID。
     *
     * @param candidate 外部傳入的追蹤碼（可為 {@code null}）
     * @return 通過驗證的追蹤碼或新產生的 UUID
     */
    public static String resolveOrGenerate(String candidate) {
        return isValid(candidate) ? candidate : generate();
    }

    /**
     * 取得目前執行緒 MDC 內的追蹤碼。
     *
     * @return 目前請求的追蹤碼；若未設定則為 {@code null}
     */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /**
     * 將追蹤碼寫入目前執行緒的 MDC；若傳入空白則視同清除。
     *
     * @param traceId 欲綁定的追蹤碼
     */
    public static void set(String traceId) {
        if (StringUtils.isBlank(traceId)) {
            MDC.remove(MDC_KEY);
            return;
        }
        MDC.put(MDC_KEY, traceId);
    }

    /**
     * 清除目前執行緒 MDC 內的追蹤碼，防止執行緒池重複使用時發生上下文汙染。
     */
    public static void clear() {
        MDC.remove(MDC_KEY);
    }
}
