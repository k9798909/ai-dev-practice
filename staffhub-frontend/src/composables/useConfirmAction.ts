import { ElMessage, ElMessageBox } from 'element-plus'

import { useAsyncAction } from './useFormAction'

/**
 * 二次確認危險／重要操作的設定選項。
 */
export interface ConfirmActionOptions {
  /** 彈窗標題 */
  title: string
  /** 確認說明文字 */
  message: string
  /** 確認按鈕文字（預設「確定」） */
  confirmButtonText?: string
  /** 取消按鈕文字（預設「取消」） */
  cancelButtonText?: string
  /** 警示圖示類型（預設 'warning'） */
  type?: 'warning' | 'info' | 'success' | 'error'
  /** 成功執行後自動顯示的 ElMessage.success 訊息（可選） */
  successMessage?: string
}

/**
 * 二次確認操作共用 Composable（遵循 ADR-005）。
 * 整合 Element Plus ElMessageBox.confirm 與 useAsyncAction：
 * 使用者取消彈窗時靜默返回不報錯；確認後自動管理 loading，成功時可自動顯示成功 Toast，
 * API 失敗則交由 Axios Response Interceptor 統一提示。
 *
 * @param options 確認彈窗文案與成功訊息設定
 * @param action 使用者按下確認後要執行的非同步函式
 */
export function useConfirmAction<TArgs extends unknown[], TResult>(
  options: ConfirmActionOptions,
  action: (...args: TArgs) => Promise<TResult>,
) {
  // 以顯式成功旗標判斷 action 是否正常完成，避免回傳 Promise<void>（undefined）或 null 時漏彈成功 Toast
  let succeeded = false
  const asyncAction = useAsyncAction(async (...args: TArgs) => {
    const value = await action(...args)
    succeeded = true
    return value
  })

  async function execute(...args: TArgs): Promise<TResult | undefined> {
    if (asyncAction.loading.value) {
      return undefined
    }

    try {
      await ElMessageBox.confirm(options.message, options.title, {
        confirmButtonText: options.confirmButtonText ?? '確定',
        cancelButtonText: options.cancelButtonText ?? '取消',
        type: options.type ?? 'warning',
      })
    } catch {
      // 使用者點擊取消或關閉彈窗，靜默中止不視為錯誤
      return undefined
    }

    succeeded = false
    const result = await asyncAction.execute(...args)
    if (succeeded && options.successMessage) {
      ElMessage.success(options.successMessage)
    }
    return result
  }

  return {
    loading: asyncAction.loading,
    errorMessage: asyncAction.errorMessage,
    traceId: asyncAction.traceId,
    execute,
  }
}
