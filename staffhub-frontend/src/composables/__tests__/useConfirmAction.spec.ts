import { ElMessage, ElMessageBox, type MessageBoxData } from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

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
})
