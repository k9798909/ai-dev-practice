import { apiClient } from './client'
import type { UserStatus } from './types'
import type { DepartmentUnitType, ManagerType } from './departments'

/**
 * 員工在職狀態（對應後端 EmploymentStatus Enum）。
 */
export type EmploymentStatus = 'ACTIVE' | 'ON_LEAVE' | 'RESIGNED'

/**
 * 通用分頁回應結構（對應後端 PageResponse<T>）。
 */
export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  total: number
  totalPages: number
}

/**
 * 員工擔任主管之組織單位摘要（對應後端 ManagedDepartmentSummary）。
 */
export interface ManagedDepartmentSummary {
  departmentId: number
  departmentCode: string
  departmentName: string
  unitType: DepartmentUnitType
  managerType: ManagerType
}

/**
 * 尚未綁定員工主檔的可選登入帳號（對應後端 AvailableUserOptionResponse）。
 */
export interface AvailableUserOption {
  id: number
  username: string
  status: UserStatus
}

/**
 * 員工清單分頁列表項目（對應後端 EmployeeListItemResponse）。
 */
export interface EmployeeListItem {
  id: number
  employeeNo: string
  userId: number | null
  username: string | null
  departmentId: number
  departmentCode: string
  departmentName: string
  fullName: string
  email: string
  phone: string | null
  jobTitle: string
  employmentStatus: EmploymentStatus
  hireDate: string
  resignDate: string | null
  version: number
  updatedAt: string
}

/**
 * 單一員工完整詳情（對應後端 EmployeeResponse）。
 */
export interface EmployeeDetail extends EmployeeListItem {
  createdAt: string | null
  managedDepartments: ManagedDepartmentSummary[]
}

/**
 * 查詢員工分頁清單參數。
 */
export interface EmployeeQueryParams {
  keyword?: string
  departmentId?: number
  includeSubDepartments?: boolean
  employmentStatus?: EmploymentStatus
  page?: number
  size?: number
}

/**
 * 新增員工主檔請求負載。
 */
export interface CreateEmployeePayload {
  employeeNo: string
  userId: number | null
  departmentId: number
  fullName: string
  email: string
  phone: string | null
  jobTitle: string
  hireDate: string
}

/**
 * 編輯員工主檔請求負載（含樂觀鎖 version）。
 */
export interface UpdateEmployeePayload extends CreateEmployeePayload {
  version: number
}

/**
 * 變更員工在職狀態請求負載（含樂觀鎖 version）。
 */
export interface UpdateEmployeeStatusPayload {
  employmentStatus: EmploymentStatus
  resignDate: string | null
  version: number
}

/**
 * 依台灣時間（Asia/Taipei）產生員工編號預設前綴 EMP-yyyyMMdd-（對應 Spec-004 AC-2）。
 */
export function buildDefaultEmployeeNoPrefix(date = new Date()): string {
  const ymd = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Taipei',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  })
    .format(date)
    .replace(/-/g, '')
  return `EMP-${ymd}-`
}

/**
 * 員工在職狀態中文標籤與語意色中繼資料。
 */
export const EMPLOYMENT_STATUS_META: Record<
  EmploymentStatus,
  { label: string; tagType: 'success' | 'warning' | 'danger' }
> = {
  ACTIVE: { label: '在職', tagType: 'success' },
  ON_LEAVE: { label: '留職停薪', tagType: 'warning' },
  RESIGNED: { label: '已離職', tagType: 'danger' },
}

/**
 * 員工主檔 API 封裝（對齊 Spec-004 後端 /api/employees/* 端點）。
 */
export const employeesApi = {
  /**
   * 查詢目前登入者本人的員工資料與管轄單位清單。
   * 尚未綁定員工主檔時後端回傳 "01"，由頁面顯示友善空狀態故設 silentError。
   */
  getMe(): Promise<EmployeeDetail> {
    return apiClient.get<EmployeeDetail>('/api/employees/me', { silentError: true })
  },

  /**
   * 依條件與階層資料範圍分頁查詢員工清單。
   */
  listEmployees(params: EmployeeQueryParams = {}): Promise<PageResponse<EmployeeListItem>> {
    return apiClient.get<PageResponse<EmployeeListItem>>('/api/employees', {
      params: { ...params },
    })
  },

  /**
   * 查詢單一員工完整詳情。
   */
  getEmployeeById(id: number): Promise<EmployeeDetail> {
    return apiClient.get<EmployeeDetail>(`/api/employees/${id}`)
  },

  /**
   * 查詢尚未綁定員工主檔的可選登入帳號清單。
   */
  listAvailableUsers(): Promise<AvailableUserOption[]> {
    return apiClient.get<AvailableUserOption[]>('/api/employees/available-users')
  },

  /**
   * 新增員工主檔（表單內聯顯示錯誤，故設 silentError）。
   */
  createEmployee(payload: CreateEmployeePayload): Promise<EmployeeDetail> {
    return apiClient.post<EmployeeDetail>('/api/employees', payload, { silentError: true })
  },

  /**
   * 編輯員工主檔（表單內聯顯示錯誤，故設 silentError）。
   */
  updateEmployee(id: number, payload: UpdateEmployeePayload): Promise<EmployeeDetail> {
    return apiClient.put<EmployeeDetail>(`/api/employees/${id}`, payload, { silentError: true })
  },

  /**
   * 變更員工在職狀態（表單內聯顯示錯誤，故設 silentError）。
   */
  updateEmployeeStatus(
    id: number,
    payload: UpdateEmployeeStatusPayload,
  ): Promise<EmployeeDetail> {
    return apiClient.patch<EmployeeDetail>(`/api/employees/${id}/status`, payload, {
      silentError: true,
    })
  },
}
