import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { authApi } from '@/api/auth'
import { ApiClientError } from '@/api/client'
import { API_STATUS, type CurrentUser } from '@/api/types'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import LoginView from '../LoginView.vue'

const mockUser: CurrentUser = {
  id: 1,
  username: 'admin',
  status: 'ACTIVE',
  roles: ['ADMIN'],
  permissions: ['employee:self', 'system:admin'],
}

/**
 * 掛載 LoginView 並建立含 Element Plus、路由與 Pinia 的獨立測試環境。
 */
async function mountLoginView(initialPath = '/login') {
  const pinia = createPinia()
  setActivePinia(pinia)

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      ...routes.slice(0, 2),
      {
        path: '/employees',
        name: 'employees',
        component: { template: '<div>員工清單</div>' },
      },
      routes[2]!,
    ],
  })

  await router.push(initialPath)
  await router.isReady()

  const wrapper = mount(LoginView, {
    global: {
      plugins: [pinia, router, ElementPlus],
    },
  })

  return { wrapper, router, pinia }
}

describe('登入頁面（src/views/LoginView.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('空白欄位提交時應顯示 Element Plus 表單必填驗證提示，且不呼叫後端登入 API', async () => {
    const loginSpy = vi.spyOn(authApi, 'login')
    const { wrapper } = await mountLoginView()

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(loginSpy).not.toHaveBeenCalled()
    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('請輸入員工帳號')
      expect(wrapper.text()).toContain('請輸入登入密碼')
    })
  })

  it('輸入正確帳密登入成功後，應導回安全的站內 redirect 路徑', async () => {
    const loginSpy = vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockUser)
    const { wrapper, router, pinia } = await mountLoginView('/login?redirect=%2Femployees')
    const dynamicPassword = crypto.randomUUID()

    await wrapper.get('#username').setValue('  admin  ')
    await wrapper.get('#password').setValue(dynamicPassword)
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(loginSpy).toHaveBeenCalledWith({
      username: 'admin',
      password: dynamicPassword,
    })

    const authStore = useAuthStore(pinia)
    expect(authStore.isAuthenticated).toBe(true)
    expect(router.currentRoute.value.fullPath).toBe('/employees')
  })

  it('當 redirect query 為惡意外站網址時，登入成功應安全回退至首頁 /', async () => {
    vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockUser)
    const { wrapper, router } = await mountLoginView(
      '/login?redirect=https%3A%2F%2Fevil.example.com%2Fsteal',
    )

    await wrapper.get('#username').setValue('admin')
    await wrapper.get('#password').setValue(crypto.randomUUID())
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe('/')
  })

  it('後端回傳 status = "02" 欄位驗證錯誤時，應透過 useFormAction 顯示於對應欄位下方', async () => {
    vi.spyOn(authApi, 'login').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.VALIDATION_ERROR,
        message: '輸入參數驗證失敗',
        errors: [{ field: 'username', message: '帳號長度不可超過 64 字元' }],
        traceId: 'trace-login-02',
      }),
    )

    const { wrapper } = await mountLoginView()
    await wrapper.get('#username').setValue('admin')
    await wrapper.get('#password').setValue(crypto.randomUUID())
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('帳號長度不可超過 64 字元')
    })
  })

  it('後端回傳 status = "03" 業務錯誤（如帳密錯誤）時，應於 alert 區塊僅顯示錯誤訊息且不顯示追蹤碼', async () => {
    vi.spyOn(authApi, 'login').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.BUSINESS_ERROR,
        message: '帳號或密碼錯誤',
        traceId: 'trace-login-03',
      }),
    )

    const { wrapper } = await mountLoginView()
    await wrapper.get('#username').setValue('admin')
    await wrapper.get('#password').setValue(crypto.randomUUID())
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    const alertBox = wrapper.get('[data-testid="login-form-error"]')
    expect(alertBox.text()).toContain('帳號或密碼錯誤')
    expect(alertBox.text()).not.toContain('追蹤碼')
    expect(alertBox.text()).not.toContain('trace-login-03')
  })

  it('後端回傳 HTTP 500 系統錯誤時，應於 alert 區塊同時顯示錯誤訊息與追蹤碼', async () => {
    vi.spyOn(authApi, 'login').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 500,
        status: API_STATUS.INTERNAL_ERROR,
        message: '系統發生未預期錯誤，請稍後再試',
        traceId: 'trace-login-500',
      }),
    )

    const { wrapper } = await mountLoginView()
    await wrapper.get('#username').setValue('admin')
    await wrapper.get('#password').setValue(crypto.randomUUID())
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    const alertBox = wrapper.get('[data-testid="login-form-error"]')
    expect(alertBox.text()).toContain('系統發生未預期錯誤，請稍後再試')
    expect(alertBox.text()).toContain('追蹤碼：trace-login-500')
  })

  it('輸入包含大寫的登入帳號時，應即時轉為小寫顯示並以小寫送出登入', async () => {
    const loginSpy = vi.spyOn(authApi, 'login').mockResolvedValueOnce(mockUser)
    const { wrapper } = await mountLoginView()
    const dynamicPassword = crypto.randomUUID()

    const usernameInput = wrapper.get('#username')
    await usernameInput.setValue('Admin.User')
    expect((usernameInput.element as HTMLInputElement).value).toBe('admin.user')

    await wrapper.get('#password').setValue(dynamicPassword)
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(loginSpy).toHaveBeenCalledWith({
      username: 'admin.user',
      password: dynamicPassword,
    })
  })
})
