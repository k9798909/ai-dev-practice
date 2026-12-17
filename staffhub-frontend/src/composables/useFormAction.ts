import { omit } from 'es-toolkit'
import { ref, type Ref } from 'vue'

import { ApiClientError, shouldExposeTraceId } from '@/api/client'
import { API_STATUS } from '@/api/types'

/**
 * 一般非同步按鈕操作的執行回傳介面（自動管理 loading 並交由 Axios 攔截器處理全域 Toast）。
 */
export interface UseAsyncActionReturn<TArgs extends unknown[], TResult> {
  loading: Ref<boolean>
  errorMessage: Ref<string>
  traceId: Ref<string>
  execute: (...args: TArgs) => Promise<TResult | undefined>
  resetError: () => void
}

/**
 * 表單提交專用 Composable 回傳介面：
 * 在自動管理 loading 的同時，將後端 ADR-003 `"02"` 欄位驗證錯誤自動映射至 fieldErrors。
 */
export interface UseFormActionReturn<TArgs extends unknown[], TResult>
  extends UseAsyncActionReturn<TArgs, TResult> {
  fieldErrors: Ref<Record<string, string>>
  clearFieldError: (field: string) => void
  reset: () => void
}

/**
 * 將後端 `"02"` 的 FieldErrorDetail 陣列轉換為欄位名稱對應訊息的物件。
 * 同欄位若有多筆錯誤訊息，保留第一筆最優先提示。
 */
function mapFieldErrors(error: ApiClientError): Record<string, string> {
  const mapped: Record<string, string> = {}
  for (const detail of error.errors) {
    if (detail.field && !(detail.field in mapped)) {
      mapped[detail.field] = detail.message
    }
  }
  return mapped
}

/**
 * 一般非同步操作共用 Composable（遵循 ADR-005）。
 * 適用於查詢、刪除、狀態切換等按鈕操作：自動管理 loading 狀態，
 * 錯誤已由 Axios Response Interceptor 統一彈出全域 Toast，呼叫端無須重複撰寫 try / catch。
 *
 * @param action 要執行的非同步 API 動作
 * @returns 具 loading、errorMessage、traceId 與安全 execute 方法的操作控制器
 */
export function useAsyncAction<TArgs extends unknown[], TResult>(
  action: (...args: TArgs) => Promise<TResult>,
): UseAsyncActionReturn<TArgs, TResult> {
  const loading = ref(false)
  const errorMessage = ref('')
  const traceId = ref('')

  function resetError(): void {
    errorMessage.value = ''
    traceId.value = ''
  }

  async function execute(...args: TArgs): Promise<TResult | undefined> {
    if (loading.value) {
      return undefined
    }

    resetError()
    loading.value = true
    try {
      return await action(...args)
    } catch (error) {
      if (error instanceof ApiClientError) {
        errorMessage.value = error.message
        traceId.value = shouldExposeTraceId(error) ? error.traceId : ''
      } else {
        errorMessage.value = '操作失敗，請稍後再試'
      }
      return undefined
    } finally {
      loading.value = false
    }
  }

  return {
    loading,
    errorMessage,
    traceId,
    execute,
    resetError,
  }
}

/**
 * 表單提交專用共用 Composable（遵循 ADR-005）。
 * 集中處理 loading 防連點、後端 `"02"` 欄位錯誤自動映射至 fieldErrors，
 * 以及 `"03"` / 系統錯誤之訊息摘要，讓表單頁面不再重複手寫 try / catch 與錯誤迴圈。
 *
 * @param action 要執行的表單送出非同步動作
 * @returns 具 loading、fieldErrors、errorMessage、traceId、clearFieldError 與 execute 的表單控制器
 */
export function useFormAction<TArgs extends unknown[], TResult>(
  action: (...args: TArgs) => Promise<TResult>,
): UseFormActionReturn<TArgs, TResult> {
  const loading = ref(false)
  const errorMessage = ref('')
  const traceId = ref('')
  const fieldErrors = ref<Record<string, string>>({})

  function resetError(): void {
    errorMessage.value = ''
    traceId.value = ''
  }

  function clearFieldError(field: string): void {
    if (field in fieldErrors.value) {
      fieldErrors.value = omit(fieldErrors.value, [field])
    }
  }

  function reset(): void {
    resetError()
    fieldErrors.value = {}
  }

  async function execute(...args: TArgs): Promise<TResult | undefined> {
    if (loading.value) {
      return undefined
    }

    reset()
    loading.value = true
    try {
      return await action(...args)
    } catch (error) {
      if (error instanceof ApiClientError) {
        traceId.value = shouldExposeTraceId(error) ? error.traceId : ''
        if (error.status === API_STATUS.VALIDATION_ERROR && error.errors.length > 0) {
          fieldErrors.value = mapFieldErrors(error)
        } else {
          errorMessage.value = error.message
        }
      } else {
        errorMessage.value = '送出失敗，請稍後再試'
      }
      return undefined
    } finally {
      loading.value = false
    }
  }

  return {
    loading,
    errorMessage,
    traceId,
    fieldErrors,
    execute,
    resetError,
    clearFieldError,
    reset,
  }
}
