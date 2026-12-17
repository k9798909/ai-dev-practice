import { describe, expect, it, vi } from 'vitest'

import { ApiClientError } from '@/api/client'
import { API_STATUS } from '@/api/types'
import { useAsyncAction, useFormAction } from '../useFormAction'

describe('共用操作 Composable（src/composables/useFormAction.ts）', () => {
  it('useFormAction 成功時應自動切換 loading 並回傳結果，不殘留錯誤', async () => {
    const action = vi.fn<(name: string) => Promise<{ ok: boolean; name: string }>>(
      async (name: string) => ({ ok: true, name }),
    )
    const { execute, loading, errorMessage, fieldErrors, traceId } = useFormAction(action)

    const resultPromise = execute('staffhub')
    expect(loading.value).toBe(true)

    const result = await resultPromise
    expect(loading.value).toBe(false)
    expect(result).toEqual({ ok: true, name: 'staffhub' })
    expect(errorMessage.value).toBe('')
    expect(fieldErrors.value).toEqual({})
    expect(traceId.value).toBe('')
  })

  it('useFormAction 遇後端 status = "02" 欄位驗證錯誤時，應自動映射至 fieldErrors 且同欄位保留首筆訊息', async () => {
    const action = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.VALIDATION_ERROR,
        message: '輸入參數驗證失敗',
        errors: [
          { field: 'username', message: '帳號不可為空白' },
          { field: 'username', message: '帳號格式錯誤' },
          { field: 'password', message: '密碼長度不足' },
        ],
        traceId: 'trace-form-02',
      })
    })

    const { execute, fieldErrors, errorMessage, traceId, clearFieldError } = useFormAction(action)
    const result = await execute()

    expect(result).toBeUndefined()
    expect(errorMessage.value).toBe('')
    expect(traceId.value).toBe('')
    expect(fieldErrors.value).toEqual({
      username: '帳號不可為空白',
      password: '密碼長度不足',
    })

    clearFieldError('username')
    expect(fieldErrors.value).toEqual({
      password: '密碼長度不足',
    })
  })

  it('useFormAction 遇後端 status = "03" 業務錯誤或 "01" 查無資料時，應記錄 errorMessage 且不暴露 traceId', async () => {
    const businessAction = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.BUSINESS_ERROR,
        message: '帳號或密碼錯誤',
        traceId: 'trace-form-03',
      })
    })

    const businessForm = useFormAction(businessAction)
    const businessResult = await businessForm.execute()

    expect(businessResult).toBeUndefined()
    expect(businessForm.fieldErrors.value).toEqual({})
    expect(businessForm.errorMessage.value).toBe('帳號或密碼錯誤')
    expect(businessForm.traceId.value).toBe('')

    const notFoundAction = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.NOT_FOUND,
        message: '查無此員工資料',
        traceId: 'trace-form-01',
      })
    })

    const notFoundAsync = useAsyncAction(notFoundAction)
    const notFoundResult = await notFoundAsync.execute()

    expect(notFoundResult).toBeUndefined()
    expect(notFoundAsync.errorMessage.value).toBe('查無此員工資料')
    expect(notFoundAsync.traceId.value).toBe('')
  })

  it('useFormAction 遇後端 HTTP 500 系統錯誤時，應保留 errorMessage 與 traceId 供問題回報', async () => {
    const action = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '系統發生未預期錯誤，請稍後再試',
        traceId: 'trace-form-500',
      })
    })

    const { execute, fieldErrors, errorMessage, traceId } = useFormAction(action)
    const result = await execute()

    expect(result).toBeUndefined()
    expect(fieldErrors.value).toEqual({})
    expect(errorMessage.value).toBe('系統發生未預期錯誤，請稍後再試')
    expect(traceId.value).toBe('trace-form-500')
  })

  it('useAsyncAction 在執行中應防止連點重複觸發，失敗時記錄友善訊息且回復 loading', async () => {
    let rejectPending!: (reason?: unknown) => void
    const action = vi.fn<() => Promise<void>>(
      () =>
        new Promise<void>((_resolve, reject) => {
          rejectPending = reject
        }),
    )

    const { execute, loading, errorMessage, traceId } = useAsyncAction(action)

    const first = execute()
    const second = execute()
    expect(action).toHaveBeenCalledTimes(1)
    expect(loading.value).toBe(true)

    rejectPending(
      new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '系統忙碌中',
        traceId: 'trace-async-500',
      }),
    )

    await expect(second).resolves.toBeUndefined()
    await expect(first).resolves.toBeUndefined()
    expect(loading.value).toBe(false)
    expect(errorMessage.value).toBe('系統忙碌中')
    expect(traceId.value).toBe('trace-async-500')
  })
})
