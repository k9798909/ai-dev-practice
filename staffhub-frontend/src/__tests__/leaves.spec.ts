import { describe, expect, it } from 'vitest'

import { formatLeaveRange } from '@/api/leaves'
import { PERMISSION_CODES } from '@/api/types'
import { resolveMenuIcon } from '@/constants/menuIcons'

describe('Spec-010 請假模組前端工具與常數', () => {
  it('formatLeaveRange 正確格式化單日與跨日時段', () => {
    expect(
      formatLeaveRange({
        startDate: '2026-12-21',
        startPeriod: 'AM',
        endDate: '2026-12-21',
        endPeriod: 'AM',
      }),
    ).toBe('2026-12-21（上午）')

    expect(
      formatLeaveRange({
        startDate: '2026-12-18',
        startPeriod: 'PM',
        endDate: '2026-12-22',
        endPeriod: 'AM',
      }),
    ).toBe('2026-12-18（下午） ~ 2026-12-22（上午）')
  })

  it('PERMISSION_CODES 包含請假三組權限碼', () => {
    expect(PERMISSION_CODES.LEAVE_SELF).toBe('leave:self')
    expect(PERMISSION_CODES.LEAVE_APPROVE).toBe('leave:approve')
    expect(PERMISSION_CODES.LEAVE_READ).toBe('leave:read')
  })

  it('menuIcons 白名單支援 Calendar 與 Checked 圖示', () => {
    expect(resolveMenuIcon('Calendar')).toBeDefined()
    expect(resolveMenuIcon('Checked')).toBeDefined()
  })
})
