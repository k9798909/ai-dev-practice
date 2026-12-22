import { apiClient } from './client'
import type { ChangePasswordRequest, CurrentUser, LoginRequest } from './types'

/**
 * 認證模組 API 封裝（對齊 Spec-002 後端 /api/auth/* 端點）。
 */
export const authApi = {
  /**
   * 主動觸發後端下發 SPA 所需的 XSRF-TOKEN Cookie。
   */
  fetchCsrf(): Promise<null> {
    return apiClient.get<null>('/api/auth/csrf', {
      skipUnauthorizedHandler: true,
      skipCsrf: true,
      silentError: true,
    })
  },

  /**
   * 以帳號密碼登入並建立伺服器端 PostgreSQL Session。
   * 登入頁採表單內聯 Alert 顯示帳密錯誤，因此設 silentError 避免重複彈出全域 Toast。
   *
   * @param payload 登入帳號與密碼（嚴禁於前端記錄密碼）
   * @returns 登入成功後的目前使用者摘要
   */
  login(payload: LoginRequest): Promise<CurrentUser> {
    return apiClient.post<CurrentUser>('/api/auth/login', payload, {
      skipUnauthorizedHandler: true,
      silentError: true,
    })
  },

  /**
   * 主動登出並銷毀後端 Session。
   */
  logout(): Promise<null> {
    return apiClient.post<null>('/api/auth/logout', undefined, {
      skipUnauthorizedHandler: true,
    })
  },

  /**
   * 查詢目前登入使用者之即時狀態、角色與細粒度功能權限碼。
   * 使用 skipUnauthorizedHandler ＋ silentError 供系統啟動靜默探測，避免未登入時重複觸發導頁或錯誤 Toast。
   */
  fetchMe(): Promise<CurrentUser> {
    return apiClient.get<CurrentUser>('/api/auth/me', {
      skipUnauthorizedHandler: true,
      silentError: true,
    })
  },

  /**
   * 本人自行修改密碼（保留目前裝置 Session 並踢除其他裝置）。
   */
  changePassword(payload: ChangePasswordRequest): Promise<CurrentUser> {
    return apiClient.post<CurrentUser>('/api/auth/change-password', payload, {
      silentError: true,
    })
  },
}
