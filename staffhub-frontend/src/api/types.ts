/**
 * 後端統一 API 回應狀態碼常數（遵循 ADR-003 混合分層制）。
 */
export const API_STATUS = {
  /** 請求成功 */
  SUCCESS: '00',
  /** 查無業務資料 */
  NOT_FOUND: '01',
  /** 輸入參數驗證失敗 */
  VALIDATION_ERROR: '02',
  /** 業務規則錯誤（如帳密錯誤、帳號停用或鎖定） */
  BUSINESS_ERROR: '03',
  /** 未登入或 Session 過期 */
  UNAUTHORIZED: '401',
  /** 已登入但權限不足或 CSRF 驗證失敗 */
  FORBIDDEN: '403',
  /** 查無此 API 路由 */
  ROUTE_NOT_FOUND: '404',
  /** 系統未預期錯誤 */
  INTERNAL_ERROR: '500',
} as const

/**
 * 單一欄位驗證錯誤明細（僅於 status = "02" 時出現）。
 */
export interface FieldErrorDetail {
  field: string
  message: string
}

/**
 * 全專案統一五欄位 API 回應信封（遵循 ADR-003）。
 */
export interface ApiResponse<T> {
  status: string
  message: string
  data: T | null
  errors: FieldErrorDetail[] | null
  traceId: string
}

/**
 * 帳號啟用狀態（對應後端 UserStatus Enum）。
 */
export type UserStatus = 'ACTIVE' | 'DISABLED' | 'LOCKED'

/**
 * 目前登入使用者摘要資訊（對應後端 CurrentUserResponse）。
 */
export interface CurrentUser {
  id: number
  username: string
  status: UserStatus
  roles: string[]
  permissions: string[]
  mustChangePassword?: boolean
}

/**
 * 個人自行修改密碼請求負載（對應後端 ChangePasswordRequest）。
 */
export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
}

/**
 * 帳號密碼登入請求負載（對應後端 LoginRequest）。
 */
export interface LoginRequest {
  username: string
  password: string
}

/**
 * 系統內建功能權限碼常數（對應後端 PermissionCodes，前端僅供 UX 呈現使用）。
 */
export const PERMISSION_CODES = {
  EMPLOYEE_SELF: 'employee:self',
  EMPLOYEE_DEPT: 'employee:dept',
  EMPLOYEE_READ: 'employee:read',
  EMPLOYEE_WRITE: 'employee:write',
  DEPARTMENT_READ: 'department:read',
  DEPARTMENT_MANAGE: 'department:manage',
  SYSTEM_ADMIN: 'system:admin',
  AUDIT_READ: 'audit:read',
  LEAVE_SELF: 'leave:self',
  LEAVE_APPROVE: 'leave:approve',
  LEAVE_READ: 'leave:read',
  LEAVE_MANAGE: 'leave:manage',
} as const
