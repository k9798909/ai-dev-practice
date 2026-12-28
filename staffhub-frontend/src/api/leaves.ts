import { apiClient, apiDownloadBlob } from './client'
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

export type LeaveReportAttendanceFilter = 'ALL' | 'HAS_LEAVE' | 'NO_LEAVE'

export interface LeaveMonthlyReportQueryParams {
  month?: string
  departmentId?: number
  keyword?: string
  attendance?: LeaveReportAttendanceFilter
  page?: number
  size?: number
}

export interface LeaveMonthlyReportSummary {
  month: string
  totalEmployees: number
  employeesWithLeave: number
  employeesWithoutLeave: number
  totalApprovedDays: number
  totalPendingDays: number
}

export interface LeaveMonthlyReportLeaveTypeOption {
  key: string
  label: string
}

export interface LeaveMonthlyReportItem {
  employeeId: number
  employeeNo: string
  employeeName: string
  departmentId: number
  departmentName: string
  employmentStatus: 'ACTIVE' | 'ON_LEAVE' | 'RESIGNED'
  approvedTotalDays: number
  approvedCount: number
  pendingDays: number
  pendingCount: number
  daysByType: Record<string, number>
}

export interface LeaveMonthlyReportResponse {
  summary: LeaveMonthlyReportSummary
  leaveTypes: LeaveMonthlyReportLeaveTypeOption[]
  items: LeaveMonthlyReportItem[]
  total: number
  page: number
  size: number
}

export type LeaveBalanceChangeType = 'GRANT' | 'ADJUST' | 'RESERVE' | 'COMMIT' | 'RELEASE'

export const LEAVE_BALANCE_CHANGE_LABELS: Record<LeaveBalanceChangeType, string> = {
  GRANT: '開帳核給',
  ADJUST: '人資調整',
  RESERVE: '送單預佔',
  COMMIT: '核准實扣',
  RELEASE: '釋放預佔',
}

export interface LeaveBalanceItem {
  id: number
  employeeId: number
  employeeNo: string
  employeeName: string
  departmentId: number
  departmentName: string
  year: number
  leaveType: string
  entitledDays: number
  pendingDays: number
  usedDays: number
  remainingDays: number
  version: number
  updatedAt: string
}

export interface LeaveBalanceLogItem {
  id: number
  balanceId: number
  employeeId: number
  employeeNo: string
  employeeName: string
  year: number
  leaveType: string
  changeType: LeaveBalanceChangeType
  deltaDays: number
  entitledAfter: number
  pendingAfter: number
  usedAfter: number
  refLeaveRequestId: number | null
  refRequestNo: string | null
  reason: string
  createdAt: string
  createdByName: string | null
}

export interface LeaveBalanceQueryParams {
  year?: number
  departmentId?: number
  leaveType?: string
  keyword?: string
  page?: number
  size?: number
}

export interface AdjustLeaveBalancePayload {
  employeeId: number
  year: number
  leaveType: string
  entitledDays: number
  reason: string
  expectedVersion?: number
}

export interface BatchInitLeaveBalancePayload {
  year: number
  leaveType: string
  defaultEntitledDays: number
  departmentId?: number
  reason?: string
}

export interface BatchInitLeaveBalanceResult {
  year: number
  leaveType: string
  createdCount: number
  skippedCount: number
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
  getMonthlyReport(query: LeaveMonthlyReportQueryParams = {}): Promise<LeaveMonthlyReportResponse> {
    return apiClient.get<LeaveMonthlyReportResponse>('/api/hr/leaves/monthly-report', {
      params: { ...query },
    })
  },
  exportMonthlyReportCsv(
    query: LeaveMonthlyReportQueryParams = {},
  ): Promise<{ blob: Blob; contentDisposition: string }> {
    return apiDownloadBlob('/api/hr/leaves/monthly-report/export', {
      params: { ...query },
    })
  },
  listMyBalances(year?: number): Promise<LeaveBalanceItem[]> {
    return apiClient.get<LeaveBalanceItem[]>('/api/leaves/balances/me', {
      params: year ? { year } : undefined,
    })
  },
  listMyBalanceLogs(params: { year?: number; page?: number; size?: number } = {}): Promise<PageResponse<LeaveBalanceLogItem>> {
    return apiClient.get<PageResponse<LeaveBalanceLogItem>>('/api/leaves/balances/me/logs', {
      params: { ...params },
    })
  },
  listTeamBalances(query: LeaveBalanceQueryParams = {}): Promise<PageResponse<LeaveBalanceItem>> {
    return apiClient.get<PageResponse<LeaveBalanceItem>>('/api/leaves/balances/team', {
      params: { ...query },
    })
  },
  listHrBalances(query: LeaveBalanceQueryParams = {}): Promise<PageResponse<LeaveBalanceItem>> {
    return apiClient.get<PageResponse<LeaveBalanceItem>>('/api/hr/leave-balances', {
      params: { ...query },
    })
  },
  listHrBalanceLogs(
    balanceId: number,
    params: { page?: number; size?: number } = {},
  ): Promise<PageResponse<LeaveBalanceLogItem>> {
    return apiClient.get<PageResponse<LeaveBalanceLogItem>>(`/api/hr/leave-balances/${balanceId}/logs`, {
      params: { ...params },
    })
  },
  adjustBalance(payload: AdjustLeaveBalancePayload): Promise<LeaveBalanceItem> {
    return apiClient.post<LeaveBalanceItem>('/api/hr/leave-balances/adjust', payload)
  },
  batchInitBalances(payload: BatchInitLeaveBalancePayload): Promise<BatchInitLeaveBalanceResult> {
    return apiClient.post<BatchInitLeaveBalanceResult>('/api/hr/leave-balances/batch-init', payload)
  },
}
