package com.staffhub.common.api;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 集中定義全系統 API 回應狀態碼與預設提示訊息（遵循 ADR-003）。
 *
 * <p>業務層（{@code HTTP 200}）區分為 {@code 00 / 01 / 02 / 03}；
 * 安全與系統層直接對齊真實 HTTP 狀態碼（{@code 401 / 403 / 404 / 500}），嚴禁於其他類別硬編碼狀態字串。
 */
@Getter
@RequiredArgsConstructor
public enum ApiStatus {
    /**
     * 請求成功（HTTP 200）。
     */
    SUCCESS("00", "成功"),
    /**
     * 查無業務資料（HTTP 200）。
     */
    NOT_FOUND("01", "查無資料"),
    /**
     * 輸入參數或請求格式驗證失敗（HTTP 200，附 {@code errors} 陣列）。
     */
    VALIDATION_ERROR("02", "輸入參數驗證失敗"),
    /**
     * 違反業務規則或狀態條件（HTTP 200）。
     */
    BUSINESS_ERROR("03", "業務規則錯誤"),
    /**
     * 未登入或 Session 已逾時（HTTP 401）。
     */
    UNAUTHORIZED("401", "未登入或登入已逾時"),
    /**
     * 權限不足、跨人存取或 CSRF 驗證失敗（HTTP 403）。
     */
    FORBIDDEN("403", "權限不足或安全驗證失敗"),
    /**
     * 查無此 API 路由（HTTP 404）。
     */
    ENDPOINT_NOT_FOUND("404", "查無此 API 路徑"),
    /**
     * 系統發生未預期例外，對外固定脫敏輸出（HTTP 500）。
     */
    INTERNAL_ERROR("500", "系統發生未預期錯誤，請稍後再試");

    private final String code;
    private final String defaultMessage;
}
