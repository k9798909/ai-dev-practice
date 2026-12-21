import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { paramsApi, type SysParamItem } from '@/api/params'
import ParamListView from '../ParamListView.vue'

const MOCK_PARAMS: SysParamItem[] = [
  {
    id: 1,
    groupCode: 'employee_status',
    paramKey: 'ACTIVE',
    paramLabel: '在職',
    sortOrder: 10,
    enabled: true,
    isSystem: true,
    description: '目前在職中',
    version: 0,
    createdAt: '2026-12-21T10:00:00',
    updatedAt: '2026-12-21T10:00:00',
  },
  {
    id: 2,
    groupCode: 'custom_group',
    paramKey: 'CUSTOM_A',
    paramLabel: '自訂選項 A',
    sortOrder: 10,
    enabled: true,
    isSystem: false,
    description: '測試用自訂參數',
    version: 1,
    createdAt: '2026-12-21T10:00:00',
    updatedAt: '2026-12-21T10:00:00',
  },
]

describe('系統參數維護頁面（src/views/admin/ParamListView.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    setActivePinia(createPinia())
    vi.spyOn(paramsApi, 'listAdminParams').mockResolvedValue({
      items: MOCK_PARAMS,
      page: 1,
      size: 20,
      total: 2,
      totalPages: 1,
    })
    vi.spyOn(paramsApi, 'listGroups').mockResolvedValue(['employee_status', 'custom_group'])
  })

  it('系統核心參數應隱藏停用與刪除按鈕並顯示系統核心標記，自訂參數應提供完整操作', async () => {
    const wrapper = mount(ParamListView, {
      global: {
        plugins: [createPinia(), ElementPlus],
      },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('employee_status')
    expect(wrapper.text()).toContain('自訂選項 A')
    expect(wrapper.findAll('[data-testid="system-badge"]').length).toBeGreaterThan(0)

    // 系統參數 (id=1)：有編輯、無停用與刪除
    expect(wrapper.find('[data-testid="edit-param-1"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="toggle-param-1"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="delete-param-1"]').exists()).toBe(false)

    // 自訂參數 (id=2)：完整編輯／停用／刪除
    expect(wrapper.find('[data-testid="edit-param-2"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="toggle-param-2"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="delete-param-2"]').exists()).toBe(true)
  })
})
