import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElDropdown } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import AppLayout from '../AppLayout.vue'

const mockAdminUser: CurrentUser = {
  id: 1,
  username: 'it-admin',
  status: 'ACTIVE',
  roles: ['IT_ADMIN'],
  permissions: ['employee:self', 'system:admin'],
}

const mockHrManagerUser: CurrentUser = {
  id: 2,
  username: 'hr-manager',
  status: 'ACTIVE',
  roles: ['HR_MANAGER'],
  permissions: [
    'employee:self',
    'employee:read',
    'employee:write',
    'department:read',
    'department:manage',
  ],
}

async function mountLayout(user: CurrentUser) {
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

  const wrapper = mount(AppLayout, {
    global: {
      plugins: [pinia, router, ElementPlus],
      stubs: {
        RouterView: { template: '<div data-testid="router-view-stub" />' },
      },
    },
  })
  await flushPromises()
  return { wrapper, router, authStore }
}

describe('企業後台主框架（src/components/layout/AppLayout.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('應依權限碼動態顯示側邊欄選單：一般員工可見總覽首頁與組織架構，管理員可見全部選單', async () => {
    const employeeView = await mountLayout({
      id: 4,
      username: 'employee',
      status: 'ACTIVE',
      roles: ['EMPLOYEE'],
      permissions: ['employee:self'],
    })
    expect(employeeView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    const empDeptLink = employeeView.wrapper.find('[data-testid="nav-item-departments"]')
    expect(empDeptLink.exists()).toBe(true)
    expect(empDeptLink.attributes('href')).toBe('/departments')
    expect(employeeView.wrapper.find('[data-testid="nav-item-employees"]').exists()).toBe(false)
    expect(employeeView.wrapper.find('[data-testid="nav-item-admin-users"]').exists()).toBe(false)
    expect(employeeView.wrapper.find('[data-testid="nav-item-system"]').exists()).toBe(false)
    employeeView.wrapper.unmount()

    const adminView = await mountLayout(mockAdminUser)
    expect(adminView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-departments"]').exists()).toBe(true)
    // IT_ADMIN 職責分離：不可見員工管理選單，僅見帳號與角色權限管理
    expect(adminView.wrapper.find('[data-testid="nav-item-employees"]').exists()).toBe(false)
    expect(adminView.wrapper.find('[data-testid="nav-item-admin-users"]').attributes('href')).toBe(
      '/admin/users',
    )
    expect(adminView.wrapper.find('[data-testid="nav-item-system"]').attributes('href')).toBe(
      '/admin/roles',
    )
    adminView.wrapper.unmount()

    const hrView = await mountLayout(mockHrManagerUser)
    expect(hrView.wrapper.find('[data-testid="nav-item-employees"]').exists()).toBe(true)
    expect(hrView.wrapper.find('[data-testid="nav-item-admin-users"]').exists()).toBe(false)
    expect(hrView.wrapper.find('[data-testid="nav-item-system"]').exists()).toBe(false)
    hrView.wrapper.unmount()
  })

  it('點擊側邊欄收合按鈕應切換收合狀態、記憶至 localStorage 且啟用導覽連結保留 aria-label', async () => {
    const { wrapper } = await mountLayout({
      id: 1,
      username: 'admin',
      status: 'ACTIVE',
      roles: ['ADMIN'],
      permissions: ['employee:self'],
    })

    expect(wrapper.find('.sh-sidebar--collapsed').exists()).toBe(false)
    await wrapper.get('[data-testid="sidebar-collapse-btn"]').trigger('click')
    expect(wrapper.find('.sh-sidebar--collapsed').exists()).toBe(true)
    expect(localStorage.getItem('staffhub-sidebar-collapsed')).toBe('true')

    const homeLink = wrapper.get('[data-testid="nav-item-home"]')
    expect(homeLink.attributes('aria-label')).toBe('總覽首頁')
    wrapper.unmount()
  })

  it('麵包屑應正確顯示目前頁面標題', async () => {
    const { wrapper } = await mountLayout(mockAdminUser)

    const breadcrumbItems = wrapper.findAll('.el-breadcrumb__inner').map((item) => item.text())
    expect(breadcrumbItems).toEqual(['StaffHub', '首頁'])
    wrapper.unmount()
  })

  it('頂部使用者選單正常登出時應清空登入態並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockResolvedValueOnce(null)
    const { wrapper, authStore, router } = await mountLayout(mockAdminUser)

    wrapper.findComponent(ElDropdown).vm.$emit('command', 'logout')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    wrapper.unmount()
  })

  it('頂部使用者選單登出遇後端 500 異常時仍應清空登入態並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '伺服器發生未預期錯誤',
        traceId: 'trace-logout-500',
      }),
    )
    const { wrapper, authStore, router } = await mountLayout(mockAdminUser)

    wrapper.findComponent(ElDropdown).vm.$emit('command', 'logout')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    wrapper.unmount()
  })
})
