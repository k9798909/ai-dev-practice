import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessage } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { paramsApi, type AuthMetadataResponse } from '@/api/params'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import HomeView from '../HomeView.vue'

const mockManagerUser: CurrentUser = {
  id: 3,
  username: 'manager',
  status: 'ACTIVE',
  roles: ['MANAGER'],
  permissions: ['employee:self', 'employee:dept'],
}

const mockMetadata: AuthMetadataResponse = {
  roles: [
    { code: 'MANAGER', name: '各級主管', description: '各級組織主管' },
    { code: 'IT_ADMIN', name: '資訊系統管理員', description: '資訊系統管理員' },
  ],
  permissions: [
    { code: 'employee:self', name: '員工自助查詢', description: '員工資料與組織範圍模組' },
    { code: 'employee:dept', name: '主管檢視管轄員工', description: '員工資料與組織範圍模組' },
    { code: 'system:admin', name: '系統帳號與權限管理', description: '系統帳號、角色與參數管理模組' },
  ],
}

/**
 * 掛載 HomeView 並預先寫入已登入使用者狀態。
 */
async function mountHomeView(user: CurrentUser = mockManagerUser) {
  const pinia = createPinia()
  setActivePinia(pinia)

  const authStore = useAuthStore(pinia)
  authStore.user = user
  authStore.initialized = true

  const router = createRouter({
    history: createMemoryHistory(),
    routes,
  })
  await router.push('/')
  await router.isReady()

  const wrapper = mount(HomeView, {
    global: {
      plugins: [pinia, router, ElementPlus],
    },
  })

  return { wrapper, router, authStore }
}

describe('認證後首頁（src/views/HomeView.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(paramsApi, 'fetchAuthMetadata').mockResolvedValue(mockMetadata)
  })

  it('應正確展示使用者帳號、狀態、角色徽章、權限碼與 hasPermission 展示區塊及安全提示', async () => {
    const { wrapper } = await mountHomeView()
    await flushPromises()

    expect(wrapper.get('[data-testid="profile-username"]').text()).toBe('manager')
    expect(wrapper.get('[data-testid="profile-id"]').text()).toBe('#3')
    expect(wrapper.get('[data-testid="profile-status"]').text()).toContain('ACTIVE')

    const roleBadges = wrapper.findAll('[data-testid="role-badge"]').map((node) => node.text())
    expect(roleBadges).toEqual(['MANAGER（各級主管）'])

    const permBadges = wrapper
      .findAll('[data-testid="permission-badge"]')
      .map((node) => node.text())
    expect(permBadges).toEqual(['employee:self', 'employee:dept'])

    // 驗證 hasPermission 卡片區分已授權與未授權，且明確標示前端僅為 UX 呈現
    expect(wrapper.get('[data-testid="ux-security-notice"]').text()).toContain('僅供使用者體驗')
    expect(wrapper.get('[data-testid="permission-card-employee:dept"]').text()).toContain('已授權')
    expect(wrapper.get('[data-testid="permission-card-system:admin"]').text()).toContain('未授權')
  })

  it('點擊「重新驗證身分」成功時應呼叫 fetchMe 並以 ElMessage.success 顯示同步成功提示', async () => {
    const fetchMeSpy = vi.spyOn(authApi, 'fetchMe').mockResolvedValueOnce(mockManagerUser)
    const successSpy = vi.spyOn(ElMessage, 'success').mockImplementation(() => ({
      close: () => {},
    }))
    const { wrapper } = await mountHomeView()

    await wrapper.get('[data-testid="refresh-session-btn"]').trigger('click')
    await flushPromises()

    expect(fetchMeSpy).toHaveBeenCalledTimes(1)
    expect(successSpy).toHaveBeenCalledWith('已完成即時身分與權限同步')
  })

  it('點擊「重新驗證身分」若後端回 401（如已遭停權）應清空狀態並導回登入頁', async () => {
    vi.spyOn(authApi, 'fetchMe').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 401,
        status: API_STATUS.UNAUTHORIZED,
        message: '帳號已停用',
        traceId: 'trace-refresh-401',
      }),
    )

    const { wrapper, router, authStore } = await mountHomeView()
    await wrapper.get('[data-testid="refresh-session-btn"]').trigger('click')
    await flushPromises()

    expect(authStore.isAuthenticated).toBe(false)
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('點擊「登出」應呼叫 logout 清空登入態並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockResolvedValueOnce(null)
    const { wrapper, router, authStore } = await mountHomeView()

    await wrapper.get('[data-testid="logout-btn"]').trigger('click')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('點擊「登出」即使後端回 500 仍應清空登入態並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '伺服器發生未預期錯誤',
        traceId: 'trace-home-logout-500',
      }),
    )
    const { wrapper, router, authStore } = await mountHomeView()

    await wrapper.get('[data-testid="logout-btn"]').trigger('click')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
  })
})
