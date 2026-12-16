package com.staffhub.config;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.api.ApiStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Spring Security 未認證請求入口處理器（取代傳統 302 導向 HTML 登入頁）。
 *
 * <p>當匿名或 Session 逾時請求存取受保護端點時，一律回傳 {@code HTTP 401} 與符合 ADR-003 的 JSON 信封。
 */
@Component
@RequiredArgsConstructor
public class ApiAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final JsonMapper jsonMapper;

    /**
     * 寫出統一格式的 {@code HTTP 401} JSON 錯誤回應。
     *
     * @param request       當前 HTTP 請求
     * @param response      當前 HTTP 回應
     * @param authException 未認證例外
     * @throws IOException 寫入回應串流失敗時拋出
     */
    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), ApiResponse.error(ApiStatus.UNAUTHORIZED));
    }
}
