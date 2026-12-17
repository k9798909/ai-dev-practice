import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it } from 'vitest'

import { useAuthStore } from '@/stores/auth'
import PageContainer from '../PageContainer.vue'
import PermissionGuard from '../PermissionGuard.vue'
import StatusTag from '../StatusTag.vue'
import ThemeToggleButton from '../ThemeToggleButton.vue'

describe('共用高頻 UI 元件（src/components/common/）', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('StatusTag 應正確顯示各領域業務狀態中文與可選英文狀態碼', () => {
    const active = mount(StatusTag, {
      props: { status: 'ACTIVE', showCode: true },
      global: { plugins: [ElementPlus] },
    })
    expect(active.text()).toBe('啟用中（ACTIVE）')

    const onLeave = mount(StatusTag, {
      props: { status: 'ON_LEAVE' },
      global: { plugins: [ElementPlus] },
    })
    expect(onLeave.text()).toBe('留職停薪')

    const unknown = mount(StatusTag, {
      props: { status: null },
      global: { plugins: [ElementPlus] },
    })
    expect(unknown.text()).toBe('未知狀態')
  })

  it('PageContainer 應渲染標準標題、副標題、actions 與主內容插槽', () => {
    const wrapper = mount(PageContainer, {
      props: {
        title: '組織架構',
        description: '維護公司、處、組階層樹',
      },
      slots: {
        actions: '<button data-testid="add-btn">新增部門</button>',
        default: '<div data-testid="page-body">部門樹內容</div>',
      },
    })

    expect(wrapper.text()).toContain('組織架構')
    expect(wrapper.text()).toContain('維護公司、處、組階層樹')
    expect(wrapper.get('[data-testid="add-btn"]').text()).toBe('新增部門')
    expect(wrapper.get('[data-testid="page-body"]').text()).toBe('部門樹內容')
  })

  it('PermissionGuard 應依目前使用者權限碼決定渲染主內容或 fallback', () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const authStore = useAuthStore(pinia)
    authStore.user = {
      id: 2,
      username: 'hr',
      status: 'ACTIVE',
      roles: ['HR'],
      permissions: ['employee:self', 'employee:manage'],
    }

    const granted = mount(PermissionGuard, {
      props: { code: 'employee:manage' },
      slots: { default: '<span>可編輯員工</span>', fallback: '<span>無權限</span>' },
      global: { plugins: [pinia] },
    })
    expect(granted.text()).toBe('可編輯員工')

    const denied = mount(PermissionGuard, {
      props: { anyOf: ['system:admin', 'employee:dept'] },
      slots: { default: '<span>系統設定</span>', fallback: '<span>僅限管理員</span>' },
      global: { plugins: [pinia] },
    })
    expect(denied.text()).toBe('僅限管理員')
  })

  it('ThemeToggleButton 點擊應即時切換 html.dark 類別', async () => {
    const wrapper = mount(ThemeToggleButton, {
      global: { plugins: [ElementPlus] },
    })

    expect(document.documentElement.classList.contains('dark')).toBe(false)
    await wrapper.get('[data-testid="theme-toggle-btn"]').trigger('click')
    expect(document.documentElement.classList.contains('dark')).toBe(true)
  })
})
