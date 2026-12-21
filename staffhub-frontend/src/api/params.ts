import { apiClient } from './client'
import type { PageResponse } from './employees'

/**
 * 角色顯示字典項目（對應後端 AuthMetadataResponse.RoleMetadataItem）。
 */
export interface RoleMetadataItem {
  code: string
  name: string
  description: string | null
}

/**
 * 權限碼顯示字典項目（對應後端 AuthMetadataResponse.PermissionMetadataItem）。
 */
export interface PermissionMetadataItem {
  code: string
  name: string
  description: string | null
}

/**
 * 角色與權限中文 Metadata 回應（對應 GET /api/auth/metadata）。
 */
export interface AuthMetadataResponse {
  roles: RoleMetadataItem[]
  permissions: PermissionMetadataItem[]
}

/**
 * 公開字典下拉選項（對應 GET /api/params）。
 */
export interface ParamOption {
  key: string
  label: string
  sortOrder: number
}

/**
 * 後台系統參數紀錄（對應後端 SysParamResponse）。
 */
export interface SysParamItem {
  id: number
  groupCode: string
  paramKey: string
  paramLabel: string
  sortOrder: number
  enabled: boolean
  isSystem: boolean
  description: string | null
  version: number
  createdAt: string
  updatedAt: string
}

/**
 * 後台系統參數查詢條件。
 */
export interface AdminSysParamQueryParams {
  groupCode?: string
  keyword?: string
  enabled?: boolean
  page?: number
  size?: number
}

/**
 * 新增系統參數請求負載。
 */
export interface CreateSysParamPayload {
  groupCode: string
  paramKey: string
  paramLabel: string
  sortOrder: number
  description?: string | null
}

/**
 * 編輯系統參數請求負載（含樂觀鎖 version）。
 */
export interface UpdateSysParamPayload extends CreateSysParamPayload {
  version: number
}

/**
 * 系統參數啟停切換請求負載（含樂觀鎖 version）。
 */
export interface UpdateSysParamStatusPayload {
  enabled: boolean
  version: number
}

/**
 * 系統參數字典與 Metadata 同步 API 封裝。
 */
export const paramsApi = {
  /**
   * 取得角色與權限中文顯示 Metadata（所有已登入者皆可呼叫）。
   */
  fetchAuthMetadata(): Promise<AuthMetadataResponse> {
    return apiClient.get<AuthMetadataResponse>('/api/auth/metadata')
  },

  /**
   * 依多個群組代碼查詢啟用中之字典選項（如 employee_status、department_level）。
   */
  fetchParamOptions(groups: string[]): Promise<Record<string, ParamOption[]>> {
    if (groups.length === 0) {
      return Promise.resolve({})
    }
    return apiClient.get<Record<string, ParamOption[]>>('/api/params', {
      params: { groups: groups.join(',') },
    })
  },

  /**
   * 分頁查詢全系統參數（需 system:admin 權限）。
   */
  listAdminParams(query: AdminSysParamQueryParams = {}): Promise<PageResponse<SysParamItem>> {
    return apiClient.get<PageResponse<SysParamItem>>('/api/admin/params', {
      params: { ...query },
    })
  },

  /**
   * 查詢既有所有 group_code 清單（需 system:admin 權限）。
   */
  listGroups(): Promise<string[]> {
    return apiClient.get<string[]>('/api/admin/params/groups')
  },

  /**
   * 新增自訂系統參數（需 system:admin 權限）。
   */
  createParam(payload: CreateSysParamPayload): Promise<SysParamItem> {
    return apiClient.post<SysParamItem>('/api/admin/params', payload)
  },

  /**
   * 編輯系統參數（需 system:admin 權限與樂觀鎖 version）。
   */
  updateParam(id: number, payload: UpdateSysParamPayload): Promise<SysParamItem> {
    return apiClient.put<SysParamItem>(`/api/admin/params/${id}`, payload)
  },

  /**
   * 啟用或停用自訂系統參數（需 system:admin 權限與樂觀鎖 version）。
   */
  updateStatus(id: number, payload: UpdateSysParamStatusPayload): Promise<SysParamItem> {
    return apiClient.patch<SysParamItem>(`/api/admin/params/${id}/status`, payload)
  },

  /**
   * 刪除自訂系統參數（需 system:admin 權限，系統保護參數不可刪除）。
   */
  async deleteParam(id: number): Promise<void> {
    await apiClient.delete(`/api/admin/params/${id}`)
  },
}
