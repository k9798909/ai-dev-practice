package com.staffhub.config;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.api.ApiStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Spring Security Filter 層的權限不足與 CSRF 驗證失敗處理器。
 *
 * <p>因 Filter 層攔截不會進入 {@code @RestControllerAdvice}，由此處理器直接輸出符合 ADR-003 規範的
 * {@code HTTP 403} 與 {@code status = "403"} JSON 信封（自動帶入當前請求 {@code traceId}）。
 */
@Component
@RequiredArgsConstructor
public class ApiAccessDeniedHandler implements AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    /**
     * 寫出統一格式的 {@code HTTP 403} JSON 錯誤回應。
     *
     * @param request               當前 HTTP 請求
     * @param response              當前 HTTP 回應
     * @param accessDeniedException 權限拒絕或 CSRF 驗證失敗例外
     * @throws IOException 寫入回應串流失敗時拋出
     */
    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), ApiResponse.error(ApiStatus.FORBIDDEN));
    }
}
