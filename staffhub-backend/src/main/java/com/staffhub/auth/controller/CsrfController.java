package com.staffhub.auth.controller;

import com.staffhub.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供單頁應用（SPA）初始化 CSRF Token 的認證輔助端點。
 *
 * <p>搭配 Spring Security 延遲載入機制，透過主動觸發 {@link CsrfToken#getToken()} 促使後端下發 {@code XSRF-TOKEN} Cookie。
 */
@Tag(name = "認證與授權", description = "SPA CSRF Token 初始化")
@RestController
@RequestMapping("/api/auth")
public class CsrfController {

    /**
     * 觸發並下發 SPA 所需的 {@code XSRF-TOKEN} Cookie。
     *
     * @param csrfToken 由 Spring Security 注入的延遲載入 CSRF Token
     * @return 成功信封（{@code status = "00"}，{@code data = null}）
     */
    @GetMapping("/csrf")
    public ApiResponse<Void> csrf(CsrfToken csrfToken) {
        // Spring Security 6/7 預設採延遲載入 CSRF Token，必須顯式呼叫 getToken() 才會寫出 Cookie
        csrfToken.getToken();
        return ApiResponse.ok(null);
    }
}
