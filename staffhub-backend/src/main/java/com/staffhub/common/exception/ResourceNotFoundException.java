package com.staffhub.common.exception;

import lombok.experimental.StandardException;

/**
 * 代表查無指定業務資料的例外（例如查無員工或假單紀錄）。
 *
 * <p>由 {@link GlobalExceptionHandler} 統一攔截並轉換為 {@code HTTP 200} ＋ {@code status = "01"} 回應，
 * 與路由不存在的 {@code HTTP 404} 明確區隔。
 */
@StandardException
public class ResourceNotFoundException extends RuntimeException {
}
