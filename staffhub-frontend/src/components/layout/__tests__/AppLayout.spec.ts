import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { menusApi, type MenuTreeNode } from '@/api/menus'
import { notificationsApi } from '@/api/notifications'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { useMenuStore } from '@/stores/menu'
import AppLayout from '../AppLayout.vue'

const mockAdminUser: CurrentUser = {
  id: 1,
  username: 'it-admin',
  status: 'ACTIVE',
  roles: ['IT_ADMIN'],
  permissions: ['employee:self', 'system:admin'],
}

const mockAdminMenuTree: MenuTreeNode[] = [
  {
    id: 1,
    code: 'home',
    title: '總覽首頁',
    menuType: 'MENU',
    path: '/',
    iconKey: 'HomeFilled',
    sortOrder: 10,
    children: [],
  },
  {
    id: 2,
    code: 'departments',
    title: '組織架構',
    menuType: 'MENU',
    path: '/departments',
    iconKey: 'OfficeBuilding',
    sortOrder: 20,
    children: [],
  },
  {
    id: 6,
    code: 'system-group',
    title: '系統管理',
    menuType: 'DIR',
    path: null,
    iconKey: 'Setting',
    sortOrder: 40,
    children: [
      {
        id: 7,
        code: 'admin-users',
        title: '帳號管理',
        menuType: 'MENU',
        path: '/admin/users',
        iconKey: 'Key',
        sortOrder: 10,
        children: [],
      },
      {
        id: 10,
        code: 'admin-menus',
        title: '選單管理',
        menuType: 'MENU',
        path: '/admin/menus',
        iconKey: 'Menu',
        sortOrder: 40,
        children: [],
      },
    ],
  },
]

const mockEmployeeMenuTree: MenuTreeNode[] = [
  {
    id: 1,
    code: 'home',
    title: '總覽首頁',
    menuType: 'MENU',
    path: '/',
    iconKey: 'HomeFilled',
    sortOrder: 10,
    children: [],
  },
  {
    id: 2,
    code: 'departments',
    title: '組織架構',
    menuType: 'MENU',
    path: '/departments',
    iconKey: 'OfficeBuilding',
    sortOrder: 20,
    children: [],
  },
]

async function mountLayout(user: CurrentUser, menus: MenuTreeNode[], initialPath = '/') {
  vi.spyOn(menusApi, 'fetchMyMenus').mockResolvedValueOnce(menus)

  const pinia = createPinia()
  setActivePinia(pinia)

  const authStore = useAuthStore(pinia)
  authStore.user = user
  authStore.initialized = true

  const menuStore = useMenuStore(pinia)

  const router = createRouter({
    history: createMemoryHistory(),
    routes,
  })
  await router.push(initialPath)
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
  return { wrapper, router, authStore, menuStore }
}

describe('企業後台主框架（src/components/layout/AppLayout.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    sessionStorage.clear()
    document.documentElement.classList.remove('dark')
    vi.spyOn(notificationsApi, 'getSummary').mockResolvedValue({
      unreadCount: 0,
      pendingActionCount: 0,
      unreadInfoCount: 0,
      recentItems: [],
    })
  })

  it('應依後端動態選單樹渲染多層側邊欄選單與目錄', async () => {
    const employeeView = await mountLayout(
      {
        id: 4,
        username: 'employee',
        status: 'ACTIVE',
        roles: ['EMPLOYEE'],
        permissions: ['employee:self'],
      },
      mockEmployeeMenuTree,
    )
    expect(employeeView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    expect(employeeView.wrapper.find('[data-testid="nav-item-departments"]').exists()).toBe(true)
    expect(employeeView.wrapper.find('[data-testid="nav-group-system-group"]').exists()).toBe(false)
    employeeView.wrapper.unmount()

    const adminView = await mountLayout(mockAdminUser, mockAdminMenuTree)
    expect(adminView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-group-system-group"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-admin-users"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-admin-menus"]').exists()).toBe(true)
    adminView.wrapper.unmount()
  })

  it('點擊側邊欄收合按鈕應切換收合狀態、記憶至 localStorage 且保留 aria-label', async () => {
    const { wrapper } = await mountLayout(mockAdminUser, mockAdminMenuTree)

    expect(wrapper.find('.sh-sidebar--collapsed').exists()).toBe(false)
    await wrapper.get('[data-testid="sidebar-collapse-btn"]').trigger('click')
    expect(wrapper.find('.sh-sidebar--collapsed').exists()).toBe(true)
    expect(localStorage.getItem('staffhub-sidebar-collapsed')).toBe('true')

    const homeLink = wrapper.get('[data-testid="nav-item-home"]')
    expect(homeLink.attributes('aria-label')).toBe('總覽首頁')
    wrapper.unmount()
  })

  it('麵包屑應依動態選單樹推導完整階層標題', async () => {
    const { wrapper } = await mountLayout(mockAdminUser, mockAdminMenuTree, '/admin/menus')

    const breadcrumbItems = wrapper.findAll('.el-breadcrumb__inner').map((item) => item.text())
    expect(breadcrumbItems).toEqual(['StaffHub', '系統管理', '選單管理'])
    wrapper.unmount()
  })

  it('頂欄登出按鈕正常登出時應清空登入態與選單快取並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockResolvedValueOnce(null)
    const { wrapper, authStore, menuStore, router } = await mountLayout(
      mockAdminUser,
      mockAdminMenuTree,
    )

    expect(menuStore.loaded).toBe(true)
    await wrapper.get('[data-testid="topbar-logout-btn"]').trigger('click')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(menuStore.loaded).toBe(false)
    expect(menuStore.tree).toEqual([])
    expect(router.currentRoute.value.name).toBe('login')
    wrapper.unmount()
  })

  it('頂欄登出按鈕登出遇後端 500 異常時仍應清空登入態並導回 /login', async () => {
    const logoutSpy = vi.spyOn(authApi, 'logout').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '伺服器發生未預期錯誤',
        traceId: 'trace-logout-500',
      }),
    )
    const { wrapper, authStore, router } = await mountLayout(mockAdminUser, mockAdminMenuTree)

    await wrapper.get('[data-testid="topbar-logout-btn"]').trigger('click')
    await flushPromises()

    expect(logoutSpy).toHaveBeenCalledTimes(1)
    expect(authStore.isAuthenticated).toBe(false)
    expect(authStore.user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
    wrapper.unmount()
  })
})
