import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { describe, expect, it, vi } from 'vitest'

import { paramsApi } from '@/api/params'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import App from '../App.vue'

describe('應用程式根元件（src/App.vue）', () => {
  it('應透過 @vueuse/core useTitle 隨目前路由 meta.title 自動同步瀏覽器分頁標題', async () => {
    vi.spyOn(paramsApi, 'fetchAuthMetadata').mockResolvedValue({ roles: [], permissions: [] })
    const pinia = createPinia()
    setActivePinia(pinia)

    const authStore = useAuthStore(pinia)
    authStore.initialized = true

    const router = createRouter({
      history: createMemoryHistory(),
      routes,
    })

    await router.push('/login')
    await router.isReady()

    mount(App, {
      global: {
        plugins: [pinia, router, ElementPlus],
      },
    })
    await flushPromises()
    expect(document.title).toBe('登入 - StaffHub')

    await router.push('/')
    await flushPromises()
    expect(document.title).toBe('首頁 - StaffHub')
  })
})
