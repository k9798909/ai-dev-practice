import { apiClient } from './client'
import type { PageResponse } from './employees'

export type LeavePeriod = 'FULL' | 'AM' | 'PM'
export type LeaveStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export const LEAVE_PERIOD_LABELS: Record<LeavePeriod, string> = {
  FULL: '全日',
  AM: '上午',
  PM: '下午',
}

export interface LeaveRequestItem {
  id: number
  requestNo: string
  employeeId: number
  employeeNo: string
  employeeName: string
  departmentId: number
  departmentName: string
  leaveType: string
  startDate: string
  startPeriod: LeavePeriod
  endDate: string
  endPeriod: LeavePeriod
  totalDays: number
  reason: string
  status: LeaveStatus
  reviewerEmployeeId: number | null
  reviewerName: string | null
  reviewedAt: string | null
  reviewComment: string | null
  version: number
  createdAt: string
  updatedAt: string
}

export interface LeaveQueryParams {
  status?: LeaveStatus | ''
  leaveType?: string
  departmentId?: number
  keyword?: string
  startDateFrom?: string
  endDateTo?: string
  page?: number
  size?: number
}

export interface CreateLeavePayload {
  leaveType: string
  startDate: string
  startPeriod: LeavePeriod
  endDate: string
  endPeriod: LeavePeriod
  reason: string
}

export interface CancelLeavePayload {
  version: number
}

export interface ApproveLeavePayload {
  version: number
  reviewComment?: string | null
}

export interface RejectLeavePayload {
  version: number
  reviewComment: string
}

export function formatLeaveRange(item: Pick<LeaveRequestItem, 'startDate' | 'startPeriod' | 'endDate' | 'endPeriod'>): string {
  const startLabel = LEAVE_PERIOD_LABELS[item.startPeriod] ?? item.startPeriod
  const endLabel = LEAVE_PERIOD_LABELS[item.endPeriod] ?? item.endPeriod
  if (item.startDate === item.endDate) {
    return `${item.startDate}（${startLabel}）`
  }
  return `${item.startDate}（${startLabel}） ~ ${item.endDate}（${endLabel}）`
}

export const leavesApi = {
  createLeave(payload: CreateLeavePayload): Promise<LeaveRequestItem> {
    return apiClient.post<LeaveRequestItem>('/api/leaves', payload)
  },
  listMyLeaves(query: LeaveQueryParams = {}): Promise<PageResponse<LeaveRequestItem>> {
    return apiClient.get<PageResponse<LeaveRequestItem>>('/api/leaves/me', {
      params: { ...query },
    })
  },
  listApprovals(query: LeaveQueryParams = {}): Promise<PageResponse<LeaveRequestItem>> {
    return apiClient.get<PageResponse<LeaveRequestItem>>('/api/leaves/approvals', {
      params: { ...query },
    })
  },
  listHrLeaves(query: LeaveQueryParams = {}): Promise<PageResponse<LeaveRequestItem>> {
    return apiClient.get<PageResponse<LeaveRequestItem>>('/api/hr/leaves', {
      params: { ...query },
    })
  },
  getById(id: number): Promise<LeaveRequestItem> {
    return apiClient.get<LeaveRequestItem>(`/api/leaves/${id}`)
  },
  cancelLeave(id: number, payload: CancelLeavePayload): Promise<LeaveRequestItem> {
    return apiClient.post<LeaveRequestItem>(`/api/leaves/${id}/cancel`, payload)
  },
  approveLeave(id: number, payload: ApproveLeavePayload): Promise<LeaveRequestItem> {
    return apiClient.post<LeaveRequestItem>(`/api/leaves/${id}/approve`, payload)
  },
  rejectLeave(id: number, payload: RejectLeavePayload): Promise<LeaveRequestItem> {
    return apiClient.post<LeaveRequestItem>(`/api/leaves/${id}/reject`, payload)
  },
}
