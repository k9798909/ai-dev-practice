package com.staffhub.common.exception;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.api.ApiStatus;
import com.staffhub.common.api.FieldErrorDetail;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.ArrayList;
import java.util.List;

/**
 * 全域 REST 例外攔截與轉換器（遵循 ADR-003 混合分層規範）。
 *
 * <p>將業務例外、輸入參數驗證失敗、權限不足、路由不存在與未預期系統錯誤統一轉換為五欄位 {@link ApiResponse}，
 * 並確保 500 錯誤完整脫敏（僅於後端日誌記錄詳細堆疊，絕不對外洩漏內部實作資訊）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 處理查無業務資料例外，轉換為 {@code HTTP 200} 與 {@code status = "01"}。
     *
     * @param ex 查無資料例外
     * @return {@code status = "01"} 錯誤信封
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.ok(ApiResponse.error(ApiStatus.NOT_FOUND, ex.getMessage()));
    }

    /**
     * 處理 {@code @Valid} 物件綁定與驗證失敗（含 {@code MethodArgumentNotValidException} 與表單／查詢參數 {@code BindException}）。
     *
     * @param ex 參數綁定與驗證例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封（含欄位明細陣列）
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Void>> handleBindException(BindException ex) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.add(new FieldErrorDetail(
                    fieldError.getField(), resolveValidationMessage(fieldError.getDefaultMessage())));
        }
        for (ObjectError globalError : ex.getBindingResult().getGlobalErrors()) {
            errors.add(new FieldErrorDetail(
                    globalError.getObjectName(), resolveValidationMessage(globalError.getDefaultMessage())));
        }
        return ResponseEntity.ok(ApiResponse.validationError(errors));
    }

    /**
     * 處理 Jakarta Bean Validation {@link ConstraintViolationException}（常見於方法層級參數驗證）。
     *
     * @param ex 約束驗證違規例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        List<FieldErrorDetail> errors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldErrorDetail(
                        extractFieldName(violation), resolveValidationMessage(violation.getMessage())))
                .toList();
        return ResponseEntity.ok(ApiResponse.validationError(errors));
    }

    /**
     * 處理 Spring MVC 方法參數驗證例外（如 {@code @RequestParam} / {@code @PathVariable} 搭配驗證註解）。
     *
     * @param ex Controller 方法參數驗證例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            if (result instanceof ParameterErrors parameterErrors) {
                for (FieldError fieldError : parameterErrors.getFieldErrors()) {
                    errors.add(new FieldErrorDetail(
                            fieldError.getField(), resolveValidationMessage(fieldError.getDefaultMessage())));
                }
                for (ObjectError globalError : parameterErrors.getGlobalErrors()) {
                    errors.add(new FieldErrorDetail(
                            globalError.getObjectName(), resolveValidationMessage(globalError.getDefaultMessage())));
                }
            } else {
                String paramName = result.getMethodParameter().getParameterName();
                String resolvedField = (paramName != null && !paramName.isBlank()) ? paramName : "parameter";
                for (MessageSourceResolvable error : result.getResolvableErrors()) {
                    errors.add(
                            new FieldErrorDetail(resolvedField, resolveValidationMessage(error.getDefaultMessage())));
                }
            }
        }
        return ResponseEntity.ok(ApiResponse.validationError(errors));
    }

    /**
     * 處理請求 Body 無法解析或 JSON 語法錯誤。
     *
     * @param ex 請求內容解析例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封（含 {@code field = "body"} 明細）
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.ok(
                ApiResponse.validationError("請求內容格式不正確", List.of(new FieldErrorDetail("body", "請求內容格式不正確"))));
    }

    /**
     * 處理不支援的 HTTP 方法，避免誤落入 500 系統錯誤告警。
     *
     * @param ex 不支援之 HTTP 方法例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.ok(
                ApiResponse.validationError("不支援的請求方法", List.of(new FieldErrorDetail("method", "不支援的 HTTP 方法"))));
    }

    /**
     * 處理不支援的 {@code Content-Type} 媒體型別，避免誤落入 500 系統錯誤告警。
     *
     * @param ex 不支援之媒體型別例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.ok(ApiResponse.validationError(
                "不支援的內容型別", List.of(new FieldErrorDetail("Content-Type", "請使用正確的 Content-Type"))));
    }

    /**
     * 處理路徑變數或查詢參數型別轉換失敗。
     *
     * @param ex 參數型別不符例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String fieldName = (ex.getName() != null && !ex.getName().isBlank()) ? ex.getName() : "parameter";
        return ResponseEntity.ok(ApiResponse.validationError(List.of(new FieldErrorDetail(fieldName, "參數型別不正確"))));
    }

    /**
     * 處理缺少必要查詢參數（{@code @RequestParam(required = true)}）。
     *
     * @param ex 缺少必要請求參數例外
     * @return {@code HTTP 200} 與 {@code status = "02"} 驗證錯誤信封
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex) {
        return ResponseEntity.ok(
                ApiResponse.validationError(List.of(new FieldErrorDetail(ex.getParameterName(), "缺少必要請求參數"))));
    }

    /**
     * 處理業務規則拒絕例外，轉換為 {@code HTTP 200} 與 {@code status = "03"}。
     *
     * @param ex 業務規則例外
     * @return {@code status = "03"} 錯誤信封
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
        return ResponseEntity.ok(ApiResponse.error(ApiStatus.BUSINESS_ERROR, ex.getMessage()));
    }

    /**
     * 處理方法層級授權失敗（如 {@code @PreAuthorize} 拒絕），回傳真實 {@code HTTP 403} 與 {@code status = "403"}。
     *
     * @param ex 權限不足例外
     * @return {@code HTTP 403} 與 {@code status = "403"} 錯誤信封
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(ApiStatus.FORBIDDEN));
    }

    /**
     * 處理查無對應 API 路由，回傳真實 {@code HTTP 404} 與 {@code status = "404"}。
     *
     * @param ex 路由或資源不存在例外
     * @return {@code HTTP 404} 與 {@code status = "404"} 錯誤信封
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiResponse<Void>> handleEndpointNotFound(Exception ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error(ApiStatus.ENDPOINT_NOT_FOUND));
    }

    /**
     * 兜底處理所有未預期系統例外，於後端完整記錄堆疊（MDC 自動帶入 {@code traceId}），對外僅回傳固定脫敏訊息。
     *
     * @param ex 未預期系統例外
     * @return {@code HTTP 500} 與 {@code status = "500"} 脫敏錯誤信封
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(ApiStatus.INTERNAL_ERROR));
    }

    private String extractFieldName(ConstraintViolation<?> violation) {
        String leafName = null;
        for (Path.Node node : violation.getPropertyPath()) {
            if (node.getName() != null && !node.getName().isBlank()) {
                leafName = node.getName();
            }
        }
        return (leafName != null) ? leafName : violation.getPropertyPath().toString();
    }

    private String resolveValidationMessage(String message) {
        return (message == null || message.isBlank()) ? ApiStatus.VALIDATION_ERROR.getDefaultMessage() : message;
    }
}
