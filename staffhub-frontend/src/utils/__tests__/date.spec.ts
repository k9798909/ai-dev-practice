import { describe, expect, it } from 'vitest'

import { formatDate, formatDateTime } from '../date'

describe('日期時間格式化工具（src/utils/date.ts）', () => {
  it('應正確將合法日期與時間字串格式化為標準台灣企業顯示格式', () => {
    expect(formatDate('2026-12-17T09:30:45')).toBe('2026-12-17')
    expect(formatDateTime('2026-12-17T09:30:45')).toBe('2026-12-17 09:30:45')
  })

  it('空值或無效日期字串應安全回傳 fallback 文字', () => {
    expect(formatDate(null)).toBe('-')
    expect(formatDate(undefined)).toBe('-')
    expect(formatDate('not-a-date')).toBe('-')
    expect(formatDateTime('', '尚未登入')).toBe('尚未登入')
  })
})
