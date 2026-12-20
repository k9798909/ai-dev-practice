import { apiClient } from './client'

/**
 * 組織單位層級（對應後端 DepartmentUnitType Enum）。
 */
export type DepartmentUnitType = 'COMPANY' | 'DIVISION' | 'TEAM'

/**
 * 組織單位業務狀態（對應後端 DepartmentStatus Enum）。
 */
export type DepartmentStatus = 'ACTIVE' | 'INACTIVE'

/**
 * 組織單位主管性質（對應後端 ManagerType Enum）。
 */
export type ManagerType = 'PRIMARY' | 'DEPUTY'

/**
 * 組織單位主管指派項目（對應後端 DepartmentManagerResponse）。
 */
export interface DepartmentManagerItem {
  id: number
  departmentId: number
  employeeId: number
  employeeNo: string
  fullName: string
  jobTitle: string
  employmentStatus: 'ACTIVE' | 'ON_LEAVE' | 'RESIGNED'
  managerType: ManagerType
  createdAt: string
}

/**
 * 指派組織單位主管請求負載。
 */
export interface AssignDepartmentManagerPayload {
  employeeId: number
  managerType: ManagerType
}

/**
 * 組織部門樹節點（對應後端 DepartmentTreeNodeResponse）。
 */
export interface DepartmentNode {
  id: number
  code: string
  name: string
  unitType: DepartmentUnitType
  parentId: number | null
  status: DepartmentStatus
  version: number
  createdAt: string
  updatedAt: string
  children: DepartmentNode[]
}

/**
 * 單一組織單位詳情（對應後端 DepartmentResponse）。
 */
export interface DepartmentDetail {
  id: number
  code: string
  name: string
  unitType: DepartmentUnitType
  parentId: number | null
  parentName: string | null
  status: DepartmentStatus
  version: number
  createdAt: string
  updatedAt: string
}

/**
 * 新增組織單位請求負載（對應後端 CreateDepartmentRequest）。
 */
export interface CreateDepartmentPayload {
  code: string
  name: string
  unitType: DepartmentUnitType
  parentId: number | null
}

/**
 * 編輯組織單位請求負載（對應後端 UpdateDepartmentRequest，不可修改 unitType）。
 */
export interface UpdateDepartmentPayload {
  code: string
  name: string
  parentId: number | null
  version: number
}

/**
 * 停用／啟用組織單位請求負載（對應後端 UpdateDepartmentStatusRequest）。
 */
export interface UpdateDepartmentStatusPayload {
  status: DepartmentStatus
  version: number
}

/**
 * 組織層級中文標籤、對應子層級與父層級中繼資料。
 */
export const DEPARTMENT_UNIT_TYPE_META: Record<
  DepartmentUnitType,
  {
    label: string
    childType: DepartmentUnitType | null
    childLabel: string | null
    parentType: DepartmentUnitType | null
    tagType: 'primary' | 'success' | 'warning'
  }
> = {
  COMPANY: {
    label: '公司',
    childType: 'DIVISION',
    childLabel: '處',
    parentType: null,
    tagType: 'primary',
  },
  DIVISION: {
    label: '處',
    childType: 'TEAM',
    childLabel: '組',
    parentType: 'COMPANY',
    tagType: 'success',
  },
  TEAM: {
    label: '組',
    childType: null,
    childLabel: null,
    parentType: 'DIVISION',
    tagType: 'warning',
  },
}

/**
 * 組織部門樹 API 封裝（對齊 Spec-003 後端 /api/departments/* 端點）。
 */
export const departmentsApi = {
  /**
   * 查詢組織部門樹（依 code ASC, id ASC 穩定排序）。
   *
   * @param includeInactive 是否包含已停用組織單位（僅具 department:manage 權限時生效）
   */
  getDepartmentTree(includeInactive = false): Promise<DepartmentNode[]> {
    return apiClient.get<DepartmentNode[]>('/api/departments/tree', {
      params: { includeInactive },
    })
  },

  /**
   * 查詢單一組織單位詳情。
   *
   * @param id 組織單位主鍵 ID
   */
  getDepartmentById(id: number): Promise<DepartmentDetail> {
    return apiClient.get<DepartmentDetail>(`/api/departments/${id}`)
  },

  /**
   * 新增組織單位；表單彈窗會內聯顯示欄位錯誤與業務錯誤，故設 silentError 避免重複 Toast。
   *
   * @param payload 新增請求負載
   */
  createDepartment(payload: CreateDepartmentPayload): Promise<DepartmentDetail> {
    return apiClient.post<DepartmentDetail>('/api/departments', payload, {
      silentError: true,
    })
  },

  /**
   * 編輯組織單位名稱、代碼與同層上層歸屬；表單彈窗內聯顯示錯誤，故設 silentError。
   *
   * @param id 組織單位主鍵 ID
   * @param payload 編輯請求負載（含樂觀鎖 version）
   */
  updateDepartment(id: number, payload: UpdateDepartmentPayload): Promise<DepartmentDetail> {
    return apiClient.put<DepartmentDetail>(`/api/departments/${id}`, payload, {
      silentError: true,
    })
  },

  /**
   * 停用或重新啟用組織單位（錯誤交由 Axios 全域 Toast 顯示）。
   *
   * @param id 組織單位主鍵 ID
   * @param payload 目標狀態與樂觀鎖 version
   */
  updateDepartmentStatus(
    id: number,
    payload: UpdateDepartmentStatusPayload,
  ): Promise<DepartmentDetail> {
    return apiClient.patch<DepartmentDetail>(`/api/departments/${id}/status`, payload)
  },

  /**
   * 查詢指定組織單位的主管清單。
   */
  listDepartmentManagers(departmentId: number): Promise<DepartmentManagerItem[]> {
    return apiClient.get<DepartmentManagerItem[]>(`/api/departments/${departmentId}/managers`)
  },

  /**
   * 為指定組織單位指派正／副主管。
   */
  assignDepartmentManager(
    departmentId: number,
    payload: AssignDepartmentManagerPayload,
  ): Promise<DepartmentManagerItem> {
    return apiClient.post<DepartmentManagerItem>(
      `/api/departments/${departmentId}/managers`,
      payload,
      { silentError: true },
    )
  },

  /**
   * 解除指定組織單位的單一主管指派。
   */
  removeDepartmentManager(departmentId: number, employeeId: number): Promise<void> {
    return apiClient.delete<void>(`/api/departments/${departmentId}/managers/${employeeId}`)
  },
}
