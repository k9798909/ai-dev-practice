import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { API_STATUS, type ChangePasswordRequest, type CurrentUser, type LoginRequest } from '@/api/types'
import { useMenuStore } from './menu'
import { useMetadataStore } from './metadata'

/**
 * 判斷錯誤是否屬於未授權（HTTP 401 或信封 status = "401"）。
 */
function isUnauthorizedError(error: unknown): boolean {
  return (
    error instanceof ApiClientError &&
    (error.httpStatus === 401 || error.status === API_STATUS.UNAUTHORIZED)
  )
}

/**
 * 全域認證狀態管理 Store（遵循 Spec-002 與 ADR-002 Session Cookie 設計）。
 * 僅保存後端回傳之非機密使用者摘要、角色與權限碼，嚴禁暫存密碼。
 */
export const useAuthStore = defineStore('auth', () => {
  const user = ref<CurrentUser | null>(null)
  const initialized = ref(false)
  const loading = ref(false)

  // 用於併發去重，避免路由守衛與元件同時觸發多次 GET /api/auth/me
  let inFlightFetchMe: Promise<CurrentUser | null> | null = null

  const isAuthenticated = computed(() => user.value !== null)
  const mustChangePassword = computed(() => user.value?.mustChangePassword === true)
  const roles = computed<string[]>(() => user.value?.roles ?? [])
  const permissions = computed<string[]>(() => user.value?.permissions ?? [])

  /**
   * 向後端即時驗證目前 Session 並同步最新使用者資訊與權限碼。
   * 具備 in-flight 去重機制；若遇 401 未授權或連線失敗會清空本地登入態並標記已初始化。
   */
  async function fetchMe(): Promise<CurrentUser | null> {
    if (inFlightFetchMe) {
      return inFlightFetchMe
    }

    inFlightFetchMe = (async () => {
      loading.value = true
      try {
        const currentUser = await authApi.fetchMe()
        user.value = currentUser
        return currentUser
      } catch (error) {
        if (isUnauthorizedError(error)) {
          user.value = null
          return null
        }

        // 其他非預期錯誤時同樣清空本地狀態，避免在未知狀態下誤判為已登入
        user.value = null
        return null
      } finally {
        initialized.value = true
        loading.value = false
        inFlightFetchMe = null
      }
    })()

    return inFlightFetchMe
  }

  /**
   * 執行帳號密碼登入；成功後更新本地使用者資訊並標記已初始化，失敗則拋出 ApiClientError。
   *
   * @param payload 登入帳號與密碼（絕不記錄或暫存密碼）
   */
  async function login(payload: LoginRequest): Promise<CurrentUser> {
    loading.value = true
    try {
      const currentUser = await authApi.login(payload)
      user.value = currentUser
      initialized.value = true
      return currentUser
    } finally {
      loading.value = false
    }
  }

  /**
   * 主動登出並銷毀後端 Session。
   * 無論後端是否因 Session 已過期回傳 401，皆於 finally 乾淨清空本地登入狀態。
   */
  async function logout(): Promise<void> {
    loading.value = true
    try {
      await authApi.logout()
    } catch (error) {
      // Session 若已過期（401）視為已登出完成；其他例外仍向上通知但本地狀態必於 finally 清空
      if (!isUnauthorizedError(error)) {
        throw error
      }
    } finally {
      user.value = null
      initialized.value = true
      loading.value = false
      useMetadataStore().reset()
      useMenuStore().reset()
    }
  }

  /**
   * 判斷目前登入使用者是否具備指定細粒度功能權限碼（僅供前端 UX 顯示控制，實際權限由後端強制驗證）。
   *
   * @param permissionCode 功能權限碼（如 employee:read）
   */
  function hasPermission(permissionCode: string): boolean {
    return permissions.value.includes(permissionCode)
  }

  /**
   * 供 401 全域攔截器呼叫，立即清空本地登入態並維持初始化標記。
   */
  function clearAuthState(): void {
    user.value = null
    initialized.value = true
    useMetadataStore().reset()
    useMenuStore().reset()
  }

  /**
   * 本人修改密碼；成功後即時更新本地使用者摘要（含清除 mustChangePassword 旗標）。
   */
  async function changePassword(payload: ChangePasswordRequest): Promise<CurrentUser> {
    loading.value = true
    try {
      const updatedUser = await authApi.changePassword(payload)
      user.value = updatedUser
      initialized.value = true
      return updatedUser
    } finally {
      loading.value = false
    }
  }

  return {
    user,
    initialized,
    loading,
    isAuthenticated,
    mustChangePassword,
    roles,
    permissions,
    fetchMe,
    login,
    logout,
    changePassword,
    hasPermission,
    clearAuthState,
  }
})
