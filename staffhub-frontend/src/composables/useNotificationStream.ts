import { useEventSource } from '@vueuse/core'
import { ElNotification } from 'element-plus'
import { watch } from 'vue'
import type { Router } from 'vue-router'

import type { NotificationItem } from '@/api/notifications'
import { useNotificationStore } from '@/stores/notification'

/**
 * 判斷通知跳轉路由是否為安全的同源站內路徑，防止 Open Redirect。
 */
export function isSafeInternalRoute(route: string | null | undefined): route is string {
  return (
    typeof route === 'string' &&
    route.startsWith('/') &&
    !route.startsWith('//') &&
    !route.startsWith('/\\')
  )
}

/**
 * 訂閱後端 SSE 通知串流（/api/notifications/stream）。
 *
 * - notification：更新未讀數／最近 5 筆並於右下角彈出即時通知
 * - sync：重新拉取摘要（使同單位其他主管處理單據後紅點即時減少）
 * - heartbeat：維持連線活性，前端忽略
 */
export function useNotificationStream(router: Router) {
  const notificationStore = useNotificationStore()

  if (typeof EventSource === 'undefined') {
    return { close: () => undefined }
  }

  const { event, data, close } = useEventSource(
    '/api/notifications/stream',
    ['notification', 'sync', 'heartbeat'] as const,
    {
      withCredentials: true,
      autoReconnect: {
        retries: 5,
        delay: 3000,
      },
    },
  )

  watch([event, data], ([eventName, rawData]) => {
    if (!eventName) {
      return
    }
    if (eventName === 'sync') {
      void notificationStore.fetchSummary()
      return
    }
    if (eventName === 'notification' && rawData) {
      try {
        const item = JSON.parse(rawData) as NotificationItem
        notificationStore.applyIncomingNotification(item)
        const notice = ElNotification({
          title: item.title,
          message: item.content,
          type: item.level === 'ACTION' ? 'warning' : 'info',
          position: 'bottom-right',
          duration: 5000,
          onClick: () => {
            notice.close()
            if (!item.read) {
              void notificationStore.markRead(item.id).catch(() => undefined)
            }
            if (isSafeInternalRoute(item.targetRoute)) {
              void router.push(item.targetRoute)
            }
          },
        })
      } catch {
        void notificationStore.fetchSummary()
      }
    }
  })

  return { close }
}
