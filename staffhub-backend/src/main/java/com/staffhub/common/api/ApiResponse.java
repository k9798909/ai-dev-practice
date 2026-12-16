package com.staffhub.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.staffhub.common.web.TraceIdContext;

import java.util.List;
import java.util.Objects;

/**
 * 全專案統一的五欄位 API 回應信封（遵循 ADR-003 混合分層規範）。
 *
 * <p>JSON 序列化時強制保留所有欄位（包含 {@code null}），確保前端型別契約一致：
 * {@code data} 僅在成功（{@code "00"}）時承載業務 DTO；{@code errors} 僅在參數驗證失敗（{@code "02"}）時承載欄位錯誤陣列。
 *
 * @param <T>     成功時回傳的業務資料型別
 * @param status  狀態碼（由 {@link ApiStatus} 集中定義）
 * @param message 對使用者友善的簡短說明
 * @param data    成功時的業務資料，非成功狀態一律為 {@code null}
 * @param errors  參數驗證錯誤明細，僅 {@code "02"} 狀態為陣列，其餘一律為 {@code null}
 * @param traceId 該次請求的追蹤識別碼（自動取自 {@link TraceIdContext}）
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApiResponse<T>(String status, String message, T data, List<FieldErrorDetail> errors, String traceId) {

    /**
     * 建立使用預設成功訊息的成功回應（{@code status = "00"}）。
     *
     * @param <T>  回傳資料型別
     * @param data 業務資料 DTO（可為 {@code null}）
     * @return 成功回應信封
     */
    public static <T> ApiResponse<T> ok(T data) {
        return ok(ApiStatus.SUCCESS.getDefaultMessage(), data);
    }

    /**
     * 建立可自訂提示訊息的成功回應（{@code status = "00"}）。
     *
     * @param <T>     回傳資料型別
     * @param message 自訂訊息；若為空白則自動退回 {@link ApiStatus#SUCCESS} 預設訊息
     * @param data    業務資料 DTO（可為 {@code null}）
     * @return 成功回應信封
     */
    public static <T> ApiResponse<T> ok(String message, T data) {
        String resolvedMessage =
                (message == null || message.isBlank()) ? ApiStatus.SUCCESS.getDefaultMessage() : message;
        return new ApiResponse<>(ApiStatus.SUCCESS.getCode(), resolvedMessage, data, null, TraceIdContext.current());
    }

    /**
     * 建立使用預設訊息的錯誤回應（不適用於成功或參數驗證錯誤）。
     *
     * @param status 錯誤狀態碼（不可為 {@code null}、{@link ApiStatus#SUCCESS} 或 {@link ApiStatus#VALIDATION_ERROR}）
     * @return 錯誤回應信封（{@code data} 與 {@code errors} 皆為 {@code null}）
     * @throws NullPointerException     若 {@code status} 為 {@code null}
     * @throws IllegalArgumentException 若傳入 {@link ApiStatus#SUCCESS} 或 {@link ApiStatus#VALIDATION_ERROR}
     */
    public static ApiResponse<Void> error(ApiStatus status) {
        Objects.requireNonNull(status, "status must not be null");
        return error(status, status.getDefaultMessage());
    }

    /**
     * 建立自訂訊息的錯誤回應（不適用於成功或參數驗證錯誤）。
     *
     * @param status  錯誤狀態碼（不可為 {@code null}、{@link ApiStatus#SUCCESS} 或 {@link ApiStatus#VALIDATION_ERROR}）
     * @param message 自訂錯誤訊息；若為空白則自動退回該狀態預設訊息
     * @return 錯誤回應信封（{@code data} 與 {@code errors} 皆為 {@code null}）
     * @throws NullPointerException     若 {@code status} 為 {@code null}
     * @throws IllegalArgumentException 若傳入 {@link ApiStatus#SUCCESS} 或 {@link ApiStatus#VALIDATION_ERROR}
     */
    public static ApiResponse<Void> error(ApiStatus status, String message) {
        Objects.requireNonNull(status, "status must not be null");
        if (status == ApiStatus.SUCCESS) {
            throw new IllegalArgumentException("Use ok(...) for SUCCESS status");
        }
        if (status == ApiStatus.VALIDATION_ERROR) {
            throw new IllegalArgumentException("Use validationError(...) for VALIDATION_ERROR status");
        }
        String resolvedMessage = (message == null || message.isBlank()) ? status.getDefaultMessage() : message;
        return new ApiResponse<>(status.getCode(), resolvedMessage, null, null, TraceIdContext.current());
    }

    /**
     * 建立使用預設訊息的輸入參數驗證錯誤回應（{@code status = "02"}）。
     *
     * @param errors 欄位錯誤明細清單（若為 {@code null} 會轉為不可變空陣列）
     * @return 參數驗證錯誤回應信封（{@code data = null}，{@code errors} 必為陣列）
     */
    public static ApiResponse<Void> validationError(List<FieldErrorDetail> errors) {
        return validationError(ApiStatus.VALIDATION_ERROR.getDefaultMessage(), errors);
    }

    /**
     * 建立自訂訊息的輸入參數驗證錯誤回應（{@code status = "02"}）。
     *
     * @param message 自訂錯誤摘要；若為空白則自動退回 {@link ApiStatus#VALIDATION_ERROR} 預設訊息
     * @param errors  欄位錯誤明細清單（若為 {@code null} 會轉為不可變空陣列）
     * @return 參數驗證錯誤回應信封（{@code data = null}，{@code errors} 必為陣列）
     */
    public static ApiResponse<Void> validationError(String message, List<FieldErrorDetail> errors) {
        String resolvedMessage =
                (message == null || message.isBlank()) ? ApiStatus.VALIDATION_ERROR.getDefaultMessage() : message;
        List<FieldErrorDetail> safeErrors = (errors == null) ? List.of() : List.copyOf(errors);
        return new ApiResponse<>(
                ApiStatus.VALIDATION_ERROR.getCode(), resolvedMessage, null, safeErrors, TraceIdContext.current());
    }
}
