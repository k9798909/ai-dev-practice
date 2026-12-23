import { defineStore } from 'pinia'
import { ref } from 'vue'

import { notificationsApi, type NotificationItem } from '@/api/notifications'

export const LOGIN_NOTIFICATION_POPUP_KEY = 'staffhub-login-notification-shown'

export const useNotificationStore = defineStore('notification', () => {
  const unreadCount = ref(0)
  const pendingActionCount = ref(0)
  const unreadInfoCount = ref(0)
  const recentItems = ref<NotificationItem[]>([])
  const loaded = ref(false)
  const loading = ref(false)

  async function fetchSummary(): Promise<void> {
    loading.value = true
    try {
      const summary = await notificationsApi.getSummary(true)
      unreadCount.value = summary.unreadCount
      pendingActionCount.value = summary.pendingActionCount
      unreadInfoCount.value = summary.unreadInfoCount
      recentItems.value = summary.recentItems
      loaded.value = true
    } catch {
      // 背景通知同步失敗不干擾主流程
    } finally {
      loading.value = false
    }
  }

  function applyIncomingNotification(item: NotificationItem): void {
    const exists = recentItems.value.some((existing) => existing.id === item.id)
    if (!exists) {
      recentItems.value = [item, ...recentItems.value].slice(0, 5)
      if (!item.read) {
        unreadCount.value += 1
        if (item.level === 'ACTION') {
          pendingActionCount.value += 1
        } else {
          unreadInfoCount.value += 1
        }
      }
    }
  }

  async function markRead(id: number): Promise<NotificationItem> {
    const updated = await notificationsApi.markRead(id)
    const target = recentItems.value.find((item) => item.id === id)
    if (target) {
      const wasUnread = !target.read
      target.read = updated.read
      target.readAt = updated.readAt
      if (wasUnread && updated.read) {
        unreadCount.value = Math.max(0, unreadCount.value - 1)
        if (target.level === 'ACTION' && !target.resolvedAt) {
          pendingActionCount.value = Math.max(0, pendingActionCount.value - 1)
        } else if (target.level === 'INFO') {
          unreadInfoCount.value = Math.max(0, unreadInfoCount.value - 1)
        }
      }
    } else {
      await fetchSummary()
    }
    return updated
  }

  async function markAllRead(): Promise<number> {
    const result = await notificationsApi.markAllRead()
    unreadCount.value = 0
    pendingActionCount.value = 0
    unreadInfoCount.value = 0
    const nowIso = new Date().toISOString()
    recentItems.value = recentItems.value.map((item) => ({
      ...item,
      read: true,
      readAt: item.readAt ?? nowIso,
    }))
    return result.updatedCount
  }

  function hasShownLoginPopup(): boolean {
    try {
      return sessionStorage.getItem(LOGIN_NOTIFICATION_POPUP_KEY) === '1'
    } catch {
      return false
    }
  }

  function markLoginPopupShown(): void {
    try {
      sessionStorage.setItem(LOGIN_NOTIFICATION_POPUP_KEY, '1')
    } catch {
      // 忽略瀏覽器 storage 停用情境
    }
  }

  function clearLoginPopupFlag(): void {
    try {
      sessionStorage.removeItem(LOGIN_NOTIFICATION_POPUP_KEY)
    } catch {
      // 忽略瀏覽器 storage 停用情境
    }
  }

  function reset(): void {
    unreadCount.value = 0
    pendingActionCount.value = 0
    unreadInfoCount.value = 0
    recentItems.value = []
    loaded.value = false
    loading.value = false
    clearLoginPopupFlag()
  }

  return {
    unreadCount,
    pendingActionCount,
    unreadInfoCount,
    recentItems,
    loaded,
    loading,
    fetchSummary,
    applyIncomingNotification,
    markRead,
    markAllRead,
    hasShownLoginPopup,
    markLoginPopupShown,
    clearLoginPopupFlag,
    reset,
  }
})
