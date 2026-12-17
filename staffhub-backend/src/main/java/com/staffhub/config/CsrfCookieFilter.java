package com.staffhub.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * SPA 專用 CSRF Cookie 主動下發過濾器（遵循 Spring Security 官方 SPA 防護實踐）。
 *
 * <p>Spring Security 6/7 預設採延遲載入（Deferred）策略載入 {@link CsrfToken}，若請求未顯式存取 Token 值，
 * {@code CookieCsrfTokenRepository} 不會於回應標頭寫出 {@code XSRF-TOKEN} Cookie。
 * 本過濾器於安全過濾鏈中主動讀取延遲載入的 {@link CsrfToken} 並觸發 {@link CsrfToken#getToken()}，
 * 確保 SPA 前端在登入後透過一般查詢請求（例如 {@code GET /api/auth/me}）即可自動取得最新 {@code XSRF-TOKEN} Cookie，
 * 不必額外重複呼叫 {@code GET /api/auth/csrf} 才能執行後續變更類請求。
 *
 * <p>此類別刻意不標註 {@code @Component}，避免 Spring Boot 將其自動註冊為頂層 Servlet Filter；
 * 一律由 {@link SecurityConfig} 顯式掛載於 {@code SecurityFilterChain} 之指定順序。
 */
final class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // 強制觸發延遲載入的 CsrfToken 解析，促使 CookieCsrfTokenRepository 於回應中寫出 XSRF-TOKEN Cookie
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
