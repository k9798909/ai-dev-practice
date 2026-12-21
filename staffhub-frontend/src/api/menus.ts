import { apiClient } from './client'

/**
 * 動態選單節點類型。
 */
export type MenuType = 'DIR' | 'MENU'

/**
 * 使用者側邊欄動態選單樹節點（對應 GET /api/auth/menus）。
 */
export interface MenuTreeNode {
  id: number
  code: string
  title: string
  menuType: MenuType
  path: string | null
  iconKey: string | null
  sortOrder: number
  children: MenuTreeNode[]
}

/**
 * 管理端完整選單樹節點（含停用與隱藏節點，對應 GET /api/admin/menus）。
 */
export interface AdminMenuTreeNode {
  id: number
  parentId: number | null
  code: string
  title: string
  menuType: MenuType
  path: string | null
  iconKey: string | null
  requiredAnyPermissions: string | null
  sortOrder: number
  visible: boolean
  enabled: boolean
  isSystem: boolean
  version: number
  updatedAt: string
  children: AdminMenuTreeNode[]
}

/**
 * 新增選單節點請求負載。
 */
export interface CreateMenuPayload {
  parentId: number | null
  code: string
  title: string
  menuType: MenuType
  path: string | null
  iconKey: string | null
  requiredAnyPermissions: string | null
  sortOrder: number
  visible: boolean
  enabled: boolean
}

/**
 * 編輯選單節點請求負載（含樂觀鎖 version）。
 */
export interface UpdateMenuPayload extends CreateMenuPayload {
  version: number
}

/**
 * 切換選單啟停或顯示狀態請求負載（含樂觀鎖 version）。
 */
export interface UpdateMenuStatusPayload {
  enabled?: boolean
  visible?: boolean
  version: number
}

/**
 * 動態選單樹 API 封裝（對應 Spec-006）。
 */
export const menusApi = {
  /**
   * 取得目前登入使用者可見之動態選單樹（自動過濾權限碼與裁剪空目錄）。
   */
  fetchMyMenus(): Promise<MenuTreeNode[]> {
    return apiClient.get<MenuTreeNode[]>('/api/auth/menus')
  },

  /**
   * 取得管理端完整選單樹（需 system:admin 權限）。
   */
  fetchAdminMenus(): Promise<AdminMenuTreeNode[]> {
    return apiClient.get<AdminMenuTreeNode[]>('/api/admin/menus')
  },

  /**
   * 新增選單節點（需 system:admin 權限）。
   */
  createMenu(payload: CreateMenuPayload): Promise<AdminMenuTreeNode> {
    return apiClient.post<AdminMenuTreeNode>('/api/admin/menus', payload)
  },

  /**
   * 編輯選單節點（需 system:admin 權限與樂觀鎖 version）。
   */
  updateMenu(id: number, payload: UpdateMenuPayload): Promise<AdminMenuTreeNode> {
    return apiClient.put<AdminMenuTreeNode>(`/api/admin/menus/${id}`, payload)
  },

  /**
   * 切換選單節點啟用或顯示狀態（需 system:admin 權限與樂觀鎖 version）。
   */
  updateMenuStatus(id: number, payload: UpdateMenuStatusPayload): Promise<AdminMenuTreeNode> {
    return apiClient.patch<AdminMenuTreeNode>(`/api/admin/menus/${id}/status`, payload)
  },

  /**
   * 刪除自訂選單節點（需 system:admin 權限；isSystem 或尚有子節點將被後端拒絕）。
   */
  async deleteMenu(id: number): Promise<void> {
    await apiClient.delete(`/api/admin/menus/${id}`)
  },
}
