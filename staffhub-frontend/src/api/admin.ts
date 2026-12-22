import { apiClient } from './client'
import type { PageResponse } from './employees'
import type { UserStatus } from './types'

/**
 * 帳號關聯員工摘要（對應後端 AdminUserEmployeeSummary）。
 */
export interface AdminUserEmployeeSummary {
  id: number
  employeeNo: string
  fullName: string
  departmentName: string | null
}

/**
 * 系統帳號清單項目（對應後端 AdminUserListItemResponse）。
 */
export interface AdminUserListItem {
  id: number
  username: string
  status: UserStatus
  roles: string[]
  employee: AdminUserEmployeeSummary | null
  lastLoginAt: string | null
  mustChangePassword?: boolean
  lockedUntil?: string | null
  version: number
  createdAt: string
  updatedAt: string
}

/**
 * 系統帳號詳情（對應後端 AdminUserDetailResponse）。
 */
export interface AdminUserDetail extends AdminUserListItem {
  permissions: string[]
  failedLoginCount?: number
}

/**
 * 未綁定帳號之員工下拉選項（對應後端 AvailableEmployeeOptionResponse）。
 */
export interface AvailableEmployeeOption {
  id: number
  employeeNo: string
  fullName: string
  departmentName: string | null
}

/**
 * 查詢系統帳號分頁清單參數。
 */
export interface AdminUserQueryParams {
  keyword?: string
  status?: UserStatus
  roleCode?: string
  page?: number
  size?: number
}

/**
 * 開通新系統帳號請求負載。
 */
export interface CreateAdminUserPayload {
  username: string
  initialPassword: string
  roleCodes: string[]
  employeeId?: number | null
}

/**
 * 變更帳號狀態請求負載（含樂觀鎖 version）。
 */
export interface UpdateUserStatusPayload {
  status: UserStatus
  version: number
}

/**
 * 指派帳號角色請求負載（含樂觀鎖 version）。
 */
export interface UpdateUserRolesPayload {
  roleCodes: string[]
  version: number
}

/**
 * 重設帳號密碼請求負載（含樂觀鎖 version）。
 */
export interface ResetUserPasswordPayload {
  newPassword: string
  version: number
}

/**
 * 功能權限碼字典項目（對應後端 PermissionItemResponse）。
 */
export interface PermissionItem {
  id: number
  code: string
  name: string
  module: string
}

/**
 * 角色與其綁定權限碼矩陣項目（對應後端 RoleWithPermissionsResponse）。
 */
export interface RoleWithPermissions {
  id: number
  code: string
  name: string
  description: string | null
  permissionCodes: string[]
  updatedAt: string
}

/**
 * 帳號狀態顯示標籤與語意色彩。
 */
export const USER_STATUS_META: Record<
  UserStatus,
  { label: string; tagType: 'success' | 'info' | 'danger' }
> = {
  ACTIVE: { label: '啟用中', tagType: 'success' },
  DISABLED: { label: '已停用', tagType: 'info' },
  LOCKED: { label: '已鎖定', tagType: 'danger' },
}

/**
 * 系統角色代碼顯示名稱對照表。
 */
export const ROLE_DISPLAY_NAMES: Record<string, string> = {
  IT_ADMIN: '資訊系統管理員',
  HR_MANAGER: '人資主管',
  HR_STAFF: '人資專員',
  MANAGER: '各級主管',
  EMPLOYEE: '一般員工',
}

/**
 * 系統帳號與 RBAC 權限管理 API 模組（對應 Spec-005）。
 */
export const adminApi = {
  /**
   * 分頁查詢全系統登入帳號清單。
   */
  listUsers(params: AdminUserQueryParams = {}): Promise<PageResponse<AdminUserListItem>> {
    return apiClient.get<PageResponse<AdminUserListItem>>('/api/admin/users', {
      params: { ...params },
    })
  },

  /**
   * 查詢單一帳號詳情。
   */
  getUser(id: number): Promise<AdminUserDetail> {
    return apiClient.get<AdminUserDetail>(`/api/admin/users/${id}`)
  },

  /**
   * 查詢尚未綁定登入帳號的員工選項清單。
   */
  listAvailableEmployees(): Promise<AvailableEmployeeOption[]> {
    return apiClient.get<AvailableEmployeeOption[]>('/api/admin/users/available-employees')
  },

  /**
   * 開通新系統帳號。
   */
  createUser(payload: CreateAdminUserPayload): Promise<AdminUserDetail> {
    return apiClient.post<AdminUserDetail>('/api/admin/users', payload)
  },

  /**
   * 變更帳號狀態（啟用、停用或鎖定）。
   */
  updateUserStatus(id: number, payload: UpdateUserStatusPayload): Promise<AdminUserDetail> {
    return apiClient.patch<AdminUserDetail>(`/api/admin/users/${id}/status`, payload)
  },

  /**
   * 更新帳號持有之角色集合。
   */
  updateUserRoles(id: number, payload: UpdateUserRolesPayload): Promise<AdminUserDetail> {
    return apiClient.put<AdminUserDetail>(`/api/admin/users/${id}/roles`, payload)
  },

  /**
   * 重設目標帳號登入密碼。
   */
  resetUserPassword(id: number, payload: ResetUserPasswordPayload): Promise<AdminUserDetail> {
    return apiClient.patch<AdminUserDetail>(`/api/admin/users/${id}/password`, payload)
  },

  /**
   * 提前解除帳號的自動暫時鎖定。
   */
  unlockUser(id: number): Promise<AdminUserDetail> {
    return apiClient.post<AdminUserDetail>(`/api/admin/users/${id}/unlock`)
  },

  /**
   * 查詢全系統角色與各自綁定權限碼清單。
   */
  listRoles(): Promise<RoleWithPermissions[]> {
    return apiClient.get<RoleWithPermissions[]>('/api/admin/roles')
  },

  /**
   * 查詢全系統功能權限碼字典。
   */
  listPermissions(): Promise<PermissionItem[]> {
    return apiClient.get<PermissionItem[]>('/api/admin/permissions')
  },

  /**
   * 更新指定角色之功能權限碼。
   */
  updateRolePermissions(id: number, permissionCodes: string[]): Promise<RoleWithPermissions> {
    return apiClient.put<RoleWithPermissions>(`/api/admin/roles/${id}/permissions`, {
      permissionCodes,
    })
  },
}
