package com.staffhub.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 全域請求追蹤碼過濾器，以最高優先順序執行於 Spring Session 與 Spring Security Filter Chain 之前。
 *
 * <p>如此可確保即使請求在進入 Controller 前即遭安全層攔截（回傳 {@code 401} 或 {@code 403}），
 * 回應 Header、JSON {@code traceId} 與後端日誌仍擁有一致的追蹤碼；結束時一律於 {@code finally} 清除 MDC。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter implements Ordered {

    /**
     * 回傳最高過濾器優先順序，確保早於 Spring Session 與 Spring Security 執行。
     *
     * @return {@link Ordered#HIGHEST_PRECEDENCE}
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String traceId = TraceIdContext.resolveOrGenerate(request.getHeader(TraceIdContext.HEADER_NAME));
        TraceIdContext.set(traceId);
        response.setHeader(TraceIdContext.HEADER_NAME, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            TraceIdContext.clear();
        }
    }
}
