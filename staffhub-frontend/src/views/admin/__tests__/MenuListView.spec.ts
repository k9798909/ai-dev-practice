import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { menusApi, type AdminMenuTreeNode } from '@/api/menus'
import { paramsApi } from '@/api/params'
import { useMenuStore } from '@/stores/menu'
import MenuListView from '../MenuListView.vue'

const mockAdminTree: AdminMenuTreeNode[] = [
  {
    id: 1,
    parentId: null,
    code: 'system-group',
    title: '系統管理',
    menuType: 'DIR',
    path: null,
    iconKey: 'Setting',
    requiredAnyPermissions: null,
    sortOrder: 40,
    visible: true,
    enabled: true,
    isSystem: true,
    version: 0,
    updatedAt: '2026-12-21T10:00:00',
    children: [
      {
        id: 2,
        parentId: 1,
        code: 'admin-menus',
        title: '選單管理',
        menuType: 'MENU',
        path: '/admin/menus',
        iconKey: 'Menu',
        requiredAnyPermissions: 'system:admin',
        sortOrder: 40,
        visible: true,
        enabled: true,
        isSystem: true,
        version: 0,
        updatedAt: '2026-12-21T10:00:00',
        children: [],
      },
      {
        id: 3,
        parentId: 1,
        code: 'custom-page',
        title: '自訂頁面',
        menuType: 'MENU',
        path: '/custom',
        iconKey: 'Document',
        requiredAnyPermissions: null,
        sortOrder: 50,
        visible: true,
        enabled: true,
        isSystem: false,
        version: 1,
        updatedAt: '2026-12-21T10:00:00',
        children: [],
      },
    ],
  },
]

describe('動態選單管理頁（src/views/admin/MenuListView.vue）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(paramsApi, 'fetchAuthMetadata').mockResolvedValue({
      roles: [],
      permissions: [{ code: 'system:admin', name: '系統管理', description: null }],
    })
  })

  it('應正確渲染樹狀選單、標記系統核心節點並保護 admin-menus 不可停用／隱藏／刪除', async () => {
    vi.spyOn(menusApi, 'fetchAdminMenus').mockResolvedValue(mockAdminTree)

    const pinia = createPinia()
    setActivePinia(pinia)

    const wrapper = mount(MenuListView, {
      global: {
        plugins: [pinia, ElementPlus],
      },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('系統管理')
    expect(wrapper.text()).toContain('選單管理')
    expect(wrapper.text()).toContain('自訂頁面')

    // admin-menus 與 system-group 為系統核心，無刪除按鈕；custom-page 可刪除
    expect(wrapper.find('[data-testid="delete-menu-system-group"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="delete-menu-admin-menus"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="delete-menu-custom-page"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('刪除自訂選單節點後應重刷管理清單與側邊欄選單 store', async () => {
    const fetchAdminSpy = vi.spyOn(menusApi, 'fetchAdminMenus').mockResolvedValue(mockAdminTree)
    const deleteSpy = vi.spyOn(menusApi, 'deleteMenu').mockResolvedValue(undefined)
    const fetchMySpy = vi.spyOn(menusApi, 'fetchMyMenus').mockResolvedValue([])
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)

    const pinia = createPinia()
    setActivePinia(pinia)
    const menuStore = useMenuStore(pinia)

    const wrapper = mount(MenuListView, {
      global: {
        plugins: [pinia, ElementPlus],
      },
    })
    await flushPromises()

    await wrapper.get('[data-testid="delete-menu-custom-page"]').trigger('click')
    await flushPromises()

    expect(deleteSpy).toHaveBeenCalledWith(3)
    expect(fetchAdminSpy).toHaveBeenCalledTimes(2)
    expect(fetchMySpy).toHaveBeenCalledTimes(1)
    expect(menuStore.loaded).toBe(true)

    wrapper.unmount()
  })
})
