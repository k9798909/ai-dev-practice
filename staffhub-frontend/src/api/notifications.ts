import { apiClient } from './client'
import type { PageResponse } from './employees'

export type NotificationCategory = 'LEAVE' | 'SYSTEM'
export type NotificationLevel = 'ACTION' | 'INFO'

export const NOTIFICATION_CATEGORY_LABELS: Record<NotificationCategory, string> = {
  LEAVE: '請假',
  SYSTEM: '系統',
}

export const NOTIFICATION_LEVEL_LABELS: Record<NotificationLevel, string> = {
  ACTION: '待辦',
  INFO: '通知',
}

export interface NotificationItem {
  id: number
  category: NotificationCategory
  level: NotificationLevel
  title: string
  content: string
  targetRoute: string | null
  sourceType: string | null
  sourceId: number | null
  read: boolean
  readAt: string | null
  resolvedAt: string | null
  createdAt: string
}

export interface NotificationSummary {
  unreadCount: number
  pendingActionCount: number
  unreadInfoCount: number
  recentItems: NotificationItem[]
}

export interface NotificationQueryParams {
  page?: number
  pageSize?: number
  unreadOnly?: boolean
  category?: NotificationCategory | ''
}

export interface MarkAllReadResponse {
  updatedCount: number
}

export const notificationsApi = {
  getSummary(silentError = true): Promise<NotificationSummary> {
    return apiClient.get<NotificationSummary>('/api/notifications/summary', {
      silentError,
      skipUnauthorizedHandler: silentError,
    })
  },
  list(query: NotificationQueryParams = {}): Promise<PageResponse<NotificationItem>> {
    const params: Record<string, unknown> = {
      page: query.page ?? 1,
      pageSize: query.pageSize ?? 10,
      unreadOnly: Boolean(query.unreadOnly),
    }
    if (query.category) {
      params.category = query.category
    }
    return apiClient.get<PageResponse<NotificationItem>>('/api/notifications', { params })
  },
  markRead(id: number): Promise<NotificationItem> {
    return apiClient.patch<NotificationItem>(`/api/notifications/${id}/read`)
  },
  markAllRead(): Promise<MarkAllReadResponse> {
    return apiClient.patch<MarkAllReadResponse>('/api/notifications/read-all')
  },
}
