package com.staffhub.common.exception;

import lombok.experimental.StandardException;

/**
 * 代表可預期的業務規則拒絕例外（例如特休餘額不足、非法狀態轉換）。
 *
 * <p>由 {@link GlobalExceptionHandler} 統一攔截並轉換為 {@code HTTP 200} ＋ {@code status = "03"} 回應。
 */
@StandardException
public class BusinessException extends RuntimeException {
}
