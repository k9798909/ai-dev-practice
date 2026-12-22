import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { notificationsApi, type NotificationItem } from '@/api/notifications'
import { LOGIN_NOTIFICATION_POPUP_KEY, useNotificationStore } from '../notification'

const sampleAction: NotificationItem = {
  id: 10,
  category: 'LEAVE',
  level: 'ACTION',
  title: '新的請假單待審核',
  content: '測試員工 申請 特休（1 天）',
  targetRoute: '/leaves/approvals',
  sourceType: 'LEAVE_REQUEST',
  sourceId: 50,
  read: false,
  readAt: null,
  resolvedAt: null,
  createdAt: '2026-12-22T12:00:00',
}

describe('useNotificationStore', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    sessionStorage.clear()
    setActivePinia(createPinia())
  })

  it('應正確記錄與清除登入聚合彈窗 sessionStorage 旗標（AC-3）', () => {
    const store = useNotificationStore()
    expect(store.hasShownLoginPopup()).toBe(false)

    store.markLoginPopupShown()
    expect(store.hasShownLoginPopup()).toBe(true)
    expect(sessionStorage.getItem(LOGIN_NOTIFICATION_POPUP_KEY)).toBe('1')

    store.reset()
    expect(store.hasShownLoginPopup()).toBe(false)
    expect(sessionStorage.getItem(LOGIN_NOTIFICATION_POPUP_KEY)).toBeNull()
  })

  it('applyIncomingNotification 應去重並更新未讀數與最近 5 筆', () => {
    const store = useNotificationStore()
    store.applyIncomingNotification(sampleAction)
    store.applyIncomingNotification(sampleAction)

    expect(store.unreadCount).toBe(1)
    expect(store.pendingActionCount).toBe(1)
    expect(store.recentItems).toHaveLength(1)
  })

  it('markRead 應更新本地狀態並遞減對應計數', async () => {
    vi.spyOn(notificationsApi, 'markRead').mockResolvedValueOnce({
      ...sampleAction,
      read: true,
      readAt: '2026-12-22T12:05:00',
    })

    const store = useNotificationStore()
    store.applyIncomingNotification(sampleAction)

    await store.markRead(sampleAction.id)
    expect(store.unreadCount).toBe(0)
    expect(store.pendingActionCount).toBe(0)
    expect(store.recentItems[0]?.read).toBe(true)
  })
})
