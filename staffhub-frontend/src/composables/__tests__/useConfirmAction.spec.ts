import { ElMessage, ElMessageBox, type MessageBoxData } from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { ApiClientError } from '@/api/client'
import { API_STATUS } from '@/api/types'
import { useConfirmAction } from '../useConfirmAction'

describe('二次確認操作 Composable（src/composables/useConfirmAction.ts）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('使用者取消確認彈窗時應靜默返回 undefined，不執行 action 亦不彈出成功提示', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel')
    const successSpy = vi.spyOn(ElMessage, 'success')
    const action = vi.fn<(id: number) => Promise<boolean>>(async () => true)

    const { execute, loading } = useConfirmAction(
      {
        title: '停用部門',
        message: '確定要停用此部門嗎？',
        successMessage: '已成功停用部門',
      },
      action,
    )

    const result = await execute(42)

    expect(result).toBeUndefined()
    expect(action).not.toHaveBeenCalled()
    expect(successSpy).not.toHaveBeenCalled()
    expect(loading.value).toBe(false)
  })

  it('使用者點擊確認後應執行 action 並於成功時自動呼叫 ElMessage.success', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValueOnce({
      value: '',
      action: 'confirm',
    } as MessageBoxData)
    const successSpy = vi.spyOn(ElMessage, 'success').mockImplementation(() => ({
      close: () => {},
    }))
    const action = vi.fn<(id: number) => Promise<{ id: number }>>(async (id) => ({ id }))

    const { execute, loading } = useConfirmAction(
      {
        title: '停用部門',
        message: '確定要停用此部門嗎？',
        successMessage: '已成功停用部門',
      },
      action,
    )

    const result = await execute(99)

    expect(result).toEqual({ id: 99 })
    expect(action).toHaveBeenCalledWith(99)
    expect(successSpy).toHaveBeenCalledWith('已成功停用部門')
    expect(loading.value).toBe(false)
  })

  it('action 回傳 Promise<void>（undefined）或 Promise<null> 成功時皆應觸發 ElMessage.success', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue({
      value: '',
      action: 'confirm',
    } as MessageBoxData)
    const successSpy = vi.spyOn(ElMessage, 'success').mockImplementation(() => ({
      close: () => {},
    }))

    const voidAction = vi.fn<() => Promise<void>>(async () => undefined)
    const voidConfirm = useConfirmAction(
      {
        title: '刪除資料',
        message: '確定要刪除嗎？',
        successMessage: '已成功刪除（void）',
      },
      voidAction,
    )
    const voidResult = await voidConfirm.execute()
    expect(voidResult).toBeUndefined()
    expect(voidAction).toHaveBeenCalledTimes(1)
    expect(successSpy).toHaveBeenCalledWith('已成功刪除（void）')
    expect(voidConfirm.loading.value).toBe(false)

    const nullAction = vi.fn<() => Promise<null>>(async () => null)
    const nullConfirm = useConfirmAction(
      {
        title: '重設狀態',
        message: '確定要重設嗎？',
        successMessage: '已成功重設（null）',
      },
      nullAction,
    )
    const nullResult = await nullConfirm.execute()
    expect(nullResult).toBeNull()
    expect(nullAction).toHaveBeenCalledTimes(1)
    expect(successSpy).toHaveBeenCalledWith('已成功重設（null）')
    expect(nullConfirm.loading.value).toBe(false)
  })

  it('action 拋出業務錯誤（status = "03"）時不得觸發 ElMessage.success，僅記錄 errorMessage 且不暴露 traceId', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValueOnce({
      value: '',
      action: 'confirm',
    } as MessageBoxData)
    const successSpy = vi.spyOn(ElMessage, 'success')
    const failingAction = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.BUSINESS_ERROR,
        message: '該部門尚有在職員工，無法停用',
        traceId: 'trace-confirm-biz-03',
      })
    })

    const { execute, loading, errorMessage, traceId } = useConfirmAction(
      {
        title: '停用部門',
        message: '確定要停用此部門嗎？',
        successMessage: '已成功停用部門',
      },
      failingAction,
    )

    const result = await execute()

    expect(result).toBeUndefined()
    expect(failingAction).toHaveBeenCalledTimes(1)
    expect(successSpy).not.toHaveBeenCalled()
    expect(errorMessage.value).toBe('該部門尚有在職員工，無法停用')
    expect(traceId.value).toBe('')
    expect(loading.value).toBe(false)
  })

  it('action 拋出系統錯誤（HTTP 500）時不得觸發 ElMessage.success，且應保留 errorMessage 與 traceId', async () => {
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValueOnce({
      value: '',
      action: 'confirm',
    } as MessageBoxData)
    const successSpy = vi.spyOn(ElMessage, 'success')
    const failingAction = vi.fn<() => Promise<void>>(async () => {
      throw new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '系統發生未預期錯誤，請稍後再試',
        traceId: 'trace-confirm-500',
      })
    })

    const { execute, loading, errorMessage, traceId } = useConfirmAction(
      {
        title: '停用部門',
        message: '確定要停用此部門嗎？',
        successMessage: '已成功停用部門',
      },
      failingAction,
    )

    const result = await execute()

    expect(result).toBeUndefined()
    expect(failingAction).toHaveBeenCalledTimes(1)
    expect(successSpy).not.toHaveBeenCalled()
    expect(errorMessage.value).toBe('系統發生未預期錯誤，請稍後再試')
    expect(traceId.value).toBe('trace-confirm-500')
    expect(loading.value).toBe(false)
  })
})
