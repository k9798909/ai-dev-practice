import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { buildDefaultEmployeeNoPrefix, employeesApi } from '@/api/employees'
import { PERMISSION_CODES } from '@/api/types'
import { installAuthGuard, routes } from '@/router'
import { useAuthStore } from '@/stores/auth'

vi.mock('@/api/employees', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/employees')>()
  return {
    ...actual,
    employeesApi: {
      ...actual.employeesApi,
      getMe: vi.fn<typeof actual.employeesApi.getMe>(),
      listEmployees: vi.fn<typeof actual.employeesApi.listEmployees>(),
    },
  }
})

describe('Spec-004 員工編號前綴與權限路由守衛', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('buildDefaultEmployeeNoPrefix 應依台灣時間產生 EMP-yyyyMMdd- 前綴', () => {
    // UTC 2026-12-20 17:30 等於台灣時間 2026-12-21 01:30
    const crossMidnight = new Date('2026-12-20T17:30:00.000Z')
    expect(buildDefaultEmployeeNoPrefix(crossMidnight)).toBe('EMP-20261221-')
  })

  it('僅具 employee:self 之一般員工存取 /employees 應導回首頁，存取 /profile 應放行', async () => {
    const pinia = createPinia()
    const authStore = useAuthStore(pinia)
    authStore.initialized = true
    authStore.user = {
      id: 1,
      username: 'employee',
      status: 'ACTIVE',
      roles: ['EMPLOYEE'],
      permissions: [PERMISSION_CODES.EMPLOYEE_SELF],
    }

    const router = createRouter({ history: createMemoryHistory(), routes })
    installAuthGuard(router, pinia)

    await router.push('/employees')
    expect(router.currentRoute.value.name).toBe('home')

    await router.push('/profile')
    expect(router.currentRoute.value.name).toBe('profile')
  })

  it('具 employee:dept 或 employee:manage 之帳號存取 /employees 應放行', async () => {
    const pinia = createPinia()
    const authStore = useAuthStore(pinia)
    authStore.initialized = true
    authStore.user = {
      id: 2,
      username: 'manager',
      status: 'ACTIVE',
      roles: ['MANAGER'],
      permissions: [PERMISSION_CODES.EMPLOYEE_SELF, PERMISSION_CODES.EMPLOYEE_DEPT],
    }

    vi.mocked(employeesApi.listEmployees).mockResolvedValue({
      items: [],
      page: 1,
      size: 20,
      total: 0,
      totalPages: 0,
    })

    const router = createRouter({ history: createMemoryHistory(), routes })
    installAuthGuard(router, pinia)

    await router.push('/employees')
    expect(router.currentRoute.value.name).toBe('employees')
  })
})
