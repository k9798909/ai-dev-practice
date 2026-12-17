import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it } from 'vitest'

import type { CurrentUser } from '@/api/types'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import AppLayout from '../AppLayout.vue'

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
    },
  })
  await flushPromises()
  return { wrapper, router, authStore }
}

describe('企業後台主框架（src/components/layout/AppLayout.vue）', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('應依權限碼動態顯示側邊欄選單：一般員工僅見總覽首頁，管理員可見全部選單', async () => {
    const employeeView = await mountLayout({
      id: 4,
      username: 'employee',
      status: 'ACTIVE',
      roles: ['EMPLOYEE'],
      permissions: ['employee:self'],
    })
    expect(employeeView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    expect(employeeView.wrapper.find('[data-testid="nav-item-departments"]').exists()).toBe(false)
    expect(employeeView.wrapper.find('[data-testid="nav-item-employees"]').exists()).toBe(false)
    expect(employeeView.wrapper.find('[data-testid="nav-item-system"]').exists()).toBe(false)

    const adminView = await mountLayout({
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
    })
    expect(adminView.wrapper.find('[data-testid="nav-item-home"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-departments"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-employees"]').exists()).toBe(true)
    expect(adminView.wrapper.find('[data-testid="nav-item-system"]').exists()).toBe(true)
  })

  it('點擊側邊欄收合按鈕應切換收合狀態並同步記憶至 localStorage', async () => {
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
  })
})
