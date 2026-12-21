import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { apiClient, ApiClientError, httpClient, registerUnauthorizedHandler } from '@/api/client'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import { installAuthGuard, routes, setupUnauthorizedRedirect } from '../index'
import { sanitizeRedirectPath } from '../redirect'

const DummyProtectedView = defineComponent({
  template: '<div>受保護子頁面</div>',
})

const mockHrUser: CurrentUser = {
  id: 2,
  username: 'hr-manager',
  status: 'ACTIVE',
  roles: ['HR_MANAGER'],
  permissions: ['employee:self', 'employee:read', 'employee:write', 'department:read', 'department:manage'],
}

/**
 * 建立測試用記憶體 Router，並安裝與正式環境相同的認證守衛與額外受保護測試路由。
 */
function createTestRouter(pinia: ReturnType<typeof createPinia>): Router {
  const testRouter = createRouter({
    history: createMemoryHistory(),
    routes: [
      ...routes.slice(0, 2),
      {
        path: '/employees',
        name: 'employees',
        component: DummyProtectedView,
        meta: { requiresAuth: true },
      },
      routes[2]!,
    ],
  })

  installAuthGuard(testRouter, pinia)
  return testRouter
}

describe('安全重導向驗證工具（src/router/redirect.ts）', () => {
  it('應允許合法的站內相對路徑（含 query 與 hash）', () => {
    expect(sanitizeRedirectPath('/')).toBe('/')
    expect(sanitizeRedirectPath('/employees?page=2&dept=1#list')).toBe(
      '/employees?page=2&dept=1#list',
    )
  })

  it('應拒絕外站 URL、protocol-relative、反斜線繞過、非法協議與 /login 迴圈路徑', () => {
    expect(sanitizeRedirectPath('https://evil.example.com/phish')).toBe('/')
    expect(sanitizeRedirectPath('http://evil.example.com')).toBe('/')
    expect(sanitizeRedirectPath('//evil.example.com/steal')).toBe('/')
    expect(sanitizeRedirectPath('/\\evil.example.com')).toBe('/')
    expect(sanitizeRedirectPath('javascript:alert(1)')).toBe('/')
    expect(sanitizeRedirectPath('/login')).toBe('/')
    expect(sanitizeRedirectPath('/login?redirect=/')).toBe('/')
    expect(sanitizeRedirectPath(['https://evil.example.com'])).toBe('/')
    expect(sanitizeRedirectPath(undefined)).toBe('/')
  })
})

describe('Vue Router 認證守衛與 401 全域導回（src/router/index.ts）', () => {
  const originalAdapter = httpClient.defaults.adapter
  let pinia: ReturnType<typeof createPinia>

  beforeEach(() => {
    pinia = createPinia()
    setActivePinia(pinia)
    registerUnauthorizedHandler(null)
    vi.restoreAllMocks()
  })

  afterEach(() => {
    registerUnauthorizedHandler(null)
    httpClient.defaults.adapter = originalAdapter
    vi.unstubAllGlobals()
  })

  it('首次進入受保護路由時應自動呼叫 fetchMe，未登入則導回 /login 並攜帶安全 redirect', async () => {
    const fetchMeSpy = vi.spyOn(authApi, 'fetchMe').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 401,
        status: API_STATUS.UNAUTHORIZED,
        message: '尚未登入',
        traceId: 'trace-guard-401',
      }),
    )

    const testRouter = createTestRouter(pinia)
    await testRouter.push('/employees?tab=active')
    await testRouter.isReady()

    expect(fetchMeSpy).toHaveBeenCalledTimes(1)
    expect(testRouter.currentRoute.value.name).toBe('login')
    expect(testRouter.currentRoute.value.query.redirect).toBe('/employees?tab=active')
  })

  it('已登入狀態訪問 /login（guestOnly）時應自動導回首頁 /', async () => {
    vi.spyOn(authApi, 'fetchMe').mockResolvedValueOnce(mockHrUser)

    const testRouter = createTestRouter(pinia)
    await testRouter.push('/login')
    await testRouter.isReady()

    expect(testRouter.currentRoute.value.name).toBe('home')
    expect(testRouter.currentRoute.value.path).toBe('/')
  })

  it('已登入狀態應可正常存取受保護首頁 /，且後續導航不重複打 fetchMe', async () => {
    const fetchMeSpy = vi.spyOn(authApi, 'fetchMe').mockResolvedValueOnce(mockHrUser)

    const testRouter = createTestRouter(pinia)
    await testRouter.push('/')
    await testRouter.isReady()

    expect(testRouter.currentRoute.value.name).toBe('home')
    expect(fetchMeSpy).toHaveBeenCalledTimes(1)

    await testRouter.push('/employees')
    expect(testRouter.currentRoute.value.name).toBe('employees')
    expect(fetchMeSpy).toHaveBeenCalledTimes(1)
  })

  it('API 收到 401 時全域回呼應清空認證狀態並導回 /login（附帶目前站內路徑）', async () => {
    vi.spyOn(authApi, 'fetchMe').mockResolvedValueOnce(mockHrUser)

    const testRouter = createTestRouter(pinia)
    setupUnauthorizedRedirect(testRouter, pinia)

    await testRouter.push('/employees?page=3')
    await testRouter.isReady()

    const authStore = useAuthStore(pinia)
    expect(authStore.isAuthenticated).toBe(true)

    httpClient.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
      throw new AxiosError(
        'Request failed with status code 401',
        AxiosError.ERR_BAD_REQUEST,
        config,
        undefined,
        {
          data: {
            status: API_STATUS.UNAUTHORIZED,
            message: '登入工作階段已失效',
            data: null,
            errors: null,
            traceId: 'trace-global-401',
          },
          status: 401,
          statusText: 'Unauthorized',
          headers: AxiosHeaders.from({
            'Content-Type': 'application/json',
            'X-Trace-Id': 'trace-global-401',
          }),
          config,
        },
      )
    }

    await expect(apiClient.get('/api/employees')).rejects.toMatchObject({
      httpStatus: 401,
      status: '401',
    })

    // 等待非同步 router.replace 完成
    await vi.waitFor(() => {
      expect(testRouter.currentRoute.value.name).toBe('login')
    })

    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(testRouter.currentRoute.value.query.redirect).toBe('/employees?page=3')
  })
})
