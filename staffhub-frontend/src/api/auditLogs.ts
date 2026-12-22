import type { components } from '@/types/api.generated'
import { apiClient } from './client'

export type AuditFieldChange = components['schemas']['AuditFieldChange']
export type AuditLogListItem = components['schemas']['AuditLogListItemResponse']
export type AuditLogDetail = components['schemas']['AuditLogDetailResponse']
export type AuditLogPageResponse = components['schemas']['PageResponseAuditLogListItemResponse']

export interface AuditLogQueryParams {
  module?: string
  action?: string
  targetType?: string
  targetId?: string
  actorUsername?: string
  traceId?: string
  fieldName?: string
  from?: string
  to?: string
  page?: number
  size?: number
}

/**
 * 操作稽核日誌查詢 API（嚴格唯讀 Append-only，對應 Spec-007）。
 */
export const auditLogsApi = {
  listAuditLogs(params: AuditLogQueryParams = {}): Promise<AuditLogPageResponse> {
    return apiClient.get<AuditLogPageResponse>('/api/admin/audit-logs', {
      params: { ...params },
    })
  },

  getAuditLogById(id: number): Promise<AuditLogDetail> {
    return apiClient.get<AuditLogDetail>(`/api/admin/audit-logs/${id}`)
  },
}
