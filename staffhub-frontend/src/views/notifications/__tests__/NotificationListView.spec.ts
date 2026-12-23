import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { notificationsApi, type NotificationItem } from '@/api/notifications'
import { routes } from '@/router'
import { useNotificationStore } from '@/stores/notification'
import NotificationListView from '../NotificationListView.vue'

const mockItems: NotificationItem[] = [
  {
    id: 1,
    category: 'LEAVE',
    level: 'ACTION',
    title: '新的請假單待審核',
    content: '王小明 申請 特休（2 天）',
    targetRoute: '/leaves/approvals',
    sourceType: 'LEAVE_REQUEST',
    sourceId: 101,
    read: false,
    readAt: null,
    resolvedAt: null,
    createdAt: '2026-12-22T10:00:00',
  },
  {
    id: 2,
    category: 'LEAVE',
    level: 'INFO',
    title: '請假單已核准',
    content: '您的請假單（LV-20261222-0001）已核准',
    targetRoute: '/leaves/101',
    sourceType: 'LEAVE_REQUEST',
    sourceId: 101,
    read: true,
    readAt: '2026-12-22T11:00:00',
    resolvedAt: null,
    createdAt: '2026-12-22T10:30:00',
  },
]

describe('站內通知列表頁（NotificationListView.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    sessionStorage.clear()
  })

  it('應載入並呈現通知列表與未讀／已讀狀態標籤', async () => {
    vi.spyOn(notificationsApi, 'list').mockResolvedValueOnce({
      items: mockItems,
      page: 1,
      size: 10,
      total: 2,
      totalPages: 1,
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const store = useNotificationStore(pinia)
    store.unreadCount = 1

    const router = createRouter({ history: createMemoryHistory(), routes })
    await router.push('/notifications')
    await router.isReady()

    const wrapper = mount(NotificationListView, {
      global: { plugins: [pinia, router, ElementPlus] },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('新的請假單待審核')
    expect(wrapper.text()).toContain('請假單已核准')
    expect(wrapper.find('[data-testid="notifications-mark-all-btn"]').attributes('disabled')).toBeUndefined()
    wrapper.unmount()
  })

  it('點擊全部標記已讀應呼叫 API 並清空未讀數', async () => {
    vi.spyOn(notificationsApi, 'list')
      .mockResolvedValueOnce({
        items: mockItems,
        page: 1,
        size: 10,
        total: 2,
        totalPages: 1,
      })
      .mockResolvedValueOnce({
        items: mockItems.map((i) => ({ ...i, read: true })),
        page: 1,
        size: 10,
        total: 2,
        totalPages: 1,
      })
    const markAllSpy = vi.spyOn(notificationsApi, 'markAllRead').mockResolvedValueOnce({ updatedCount: 1 })

    const pinia = createPinia()
    setActivePinia(pinia)
    const store = useNotificationStore(pinia)
    store.unreadCount = 1

    const router = createRouter({ history: createMemoryHistory(), routes })
    await router.push('/notifications')
    await router.isReady()

    const wrapper = mount(NotificationListView, {
      global: { plugins: [pinia, router, ElementPlus] },
    })
    await flushPromises()

    await wrapper.get('[data-testid="notifications-mark-all-btn"]').trigger('click')
    await flushPromises()

    expect(markAllSpy).toHaveBeenCalledTimes(1)
    expect(store.unreadCount).toBe(0)
    wrapper.unmount()
  })
})
