import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { useAuthStore } from '../auth'

const mockAdminUser: CurrentUser = {
  id: 1,
  username: 'admin',
  status: 'ACTIVE',
  roles: ['ADMIN'],
  permissions: [
    'employee:self',
    'employee:dept',
    'employee:manage',
    'department:manage',
    'system:admin',
  ],
}

const mockEmployeeUser: CurrentUser = {
  id: 4,
  username: 'employee',
  status: 'ACTIVE',
  roles: ['EMPLOYEE'],
  permissions: ['employee:self'],
}

describe('認證狀態管理 Store（src/stores/auth.ts）', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('login 成功時應更新 user、權限 getters 並標記 initialized = true', async () => {
    const loginSpy = vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockAdminUser)
    const store = useAuthStore()
    const payload = {
      username: 'admin',
      password: crypto.randomUUID(),
    }

    const result = await store.login(payload)

    expect(loginSpy).toHaveBeenCalledWith(payload)
    expect(result).toEqual(mockAdminUser)
    expect(store.user).toEqual(mockAdminUser)
    expect(store.isAuthenticated).toBe(true)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
    expect(store.roles).toEqual(['ADMIN'])
    expect(store.permissions).toContain('system:admin')
  })

  it('login 失敗時應將 ApiClientError 向上拋出且不寫入 user', async () => {
    const authError = new ApiClientError({
      httpStatus: 200,
      status: API_STATUS.BUSINESS_ERROR,
      message: '帳號或密碼錯誤',
      traceId: 'trace-login-fail',
    })
    vi.spyOn(authApi, 'login').mockRejectedValueOnce(authError)
    const store = useAuthStore()

    await expect(
      store.login({ username: 'admin', password: crypto.randomUUID() }),
    ).rejects.toBe(authError)

    expect(store.user).toBeNull()
    expect(store.isAuthenticated).toBe(false)
    expect(store.loading).toBe(false)
  })

  it('fetchMe 成功時應同步使用者資料並標記 initialized = true', async () => {
    vi.spyOn(authApi, 'fetchMe').mockResolvedValueOnce(mockEmployeeUser)
    const store = useAuthStore()

    const result = await store.fetchMe()

    expect(result).toEqual(mockEmployeeUser)
    expect(store.user).toEqual(mockEmployeeUser)
    expect(store.isAuthenticated).toBe(true)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
  })

  it('fetchMe 遇到 401 時應清空 user、維持 initialized = true 並回傳 null', async () => {
    const store = useAuthStore()
    store.user = mockAdminUser

    vi.spyOn(authApi, 'fetchMe').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 401,
        status: API_STATUS.UNAUTHORIZED,
        message: '尚未登入或登入已過期',
        traceId: 'trace-me-401',
      }),
    )

    const result = await store.fetchMe()

    expect(result).toBeNull()
    expect(store.user).toBeNull()
    expect(store.isAuthenticated).toBe(false)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
  })

  it('fetchMe 同時被多處觸發時應進行 in-flight 去重，只發出一次後端請求', async () => {
    let resolveRequest: ((user: CurrentUser) => void) | undefined
    const pendingPromise = new Promise<CurrentUser>((resolve) => {
      resolveRequest = resolve
    })
    const fetchMeSpy = vi.spyOn(authApi, 'fetchMe').mockReturnValueOnce(pendingPromise)
    const store = useAuthStore()

    const firstCall = store.fetchMe()
    const secondCall = store.fetchMe()
    const thirdCall = store.fetchMe()

    expect(fetchMeSpy).toHaveBeenCalledTimes(1)
    expect(store.loading).toBe(true)

    resolveRequest!(mockAdminUser)
    const results = await Promise.all([firstCall, secondCall, thirdCall])

    expect(results).toEqual([mockAdminUser, mockAdminUser, mockAdminUser])
    expect(store.user).toEqual(mockAdminUser)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
  })

  it('logout 成功時應清空本地登入狀態並維持 initialized = true', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockResolvedValueOnce(null)
    const store = useAuthStore()
    store.user = mockAdminUser
    store.initialized = true

    await store.logout()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(store.user).toBeNull()
    expect(store.isAuthenticated).toBe(false)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
  })

  it('logout 即使後端因 Session 已過期回傳 401，仍應於 finally 乾淨清空本地狀態且不中斷登出', async () => {
    vi.spyOn(authApi, 'logout').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 401,
        status: API_STATUS.UNAUTHORIZED,
        message: 'Session 已失效',
        traceId: 'trace-logout-401',
      }),
    )
    const store = useAuthStore()
    store.user = mockEmployeeUser
    store.initialized = true

    await expect(store.logout()).resolves.toBeUndefined()

    expect(store.user).toBeNull()
    expect(store.isAuthenticated).toBe(false)
    expect(store.initialized).toBe(true)
    expect(store.loading).toBe(false)
  })

  it('hasPermission 應正確判斷目前登入者是否具備指定權限碼，clearAuthState 應立即清空狀態', () => {
    const store = useAuthStore()
    store.user = mockEmployeeUser

    expect(store.hasPermission('employee:self')).toBe(true)
    expect(store.hasPermission('employee:manage')).toBe(false)
    expect(store.hasPermission('system:admin')).toBe(false)

    store.clearAuthState()

    expect(store.user).toBeNull()
    expect(store.initialized).toBe(true)
    expect(store.hasPermission('employee:self')).toBe(false)
  })
})
