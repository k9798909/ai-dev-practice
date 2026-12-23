import { describe, expect, it } from 'vitest'

import { isSafeInternalRoute, resolveNotificationRoute } from '../notificationRoute'

describe('notificationRoute', () => {
  it('isSafeInternalRoute 應允許合法站內路徑並阻擋外站或異常路徑', () => {
    expect(isSafeInternalRoute('/leaves/approvals')).toBe(true)
    expect(isSafeInternalRoute('/leaves/101')).toBe(true)
    expect(isSafeInternalRoute('https://evil.example.com')).toBe(false)
    expect(isSafeInternalRoute('//evil.example.com')).toBe(false)
    expect(isSafeInternalRoute('/\\evil.example.com')).toBe(false)
    expect(isSafeInternalRoute(null)).toBe(false)
  })

  it('resolveNotificationRoute 應優先依請假單語意推導前端路由', () => {
    expect(
      resolveNotificationRoute({
        sourceType: 'LEAVE_REQUEST',
        level: 'ACTION',
        sourceId: 42,
        targetRoute: '/old/obsolete-path',
      }),
    ).toBe('/leaves/approvals')

    expect(
      resolveNotificationRoute({
        sourceType: 'LEAVE_REQUEST',
        level: 'INFO',
        sourceId: 42,
        targetRoute: '/old/obsolete-path',
      }),
    ).toBe('/leaves/42')
  })

  it('非已知來源類型時應 fallback 至通過安全檢查之 targetRoute', () => {
    expect(
      resolveNotificationRoute({
        sourceType: 'SYSTEM_NOTICE',
        level: 'INFO',
        sourceId: null,
        targetRoute: '/notifications',
      }),
    ).toBe('/notifications')

    expect(
      resolveNotificationRoute({
        sourceType: 'SYSTEM_NOTICE',
        level: 'INFO',
        sourceId: null,
        targetRoute: '//evil.example.com',
      }),
    ).toBeNull()
  })
})
