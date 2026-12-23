import type { NotificationItem } from '@/api/notifications'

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
 * 依通知語意（sourceType / level / sourceId）統一推導前端跳轉路由，避免前後端網址耦合與歷史死連結。
 * 僅於無對應來源規則之特殊通知（如系統公告）時，才 fallback 使用通過安全檢查之 targetRoute。
 */
export function resolveNotificationRoute(
  item: Pick<NotificationItem, 'sourceType' | 'level' | 'sourceId' | 'targetRoute'>,
): string | null {
  if (item.sourceType === 'LEAVE_REQUEST') {
    if (item.level === 'ACTION') {
      return '/leaves/approvals'
    }
    if (item.sourceId != null) {
      return `/leaves/${item.sourceId}`
    }
  }
  return isSafeInternalRoute(item.targetRoute) ? item.targetRoute : null
}
