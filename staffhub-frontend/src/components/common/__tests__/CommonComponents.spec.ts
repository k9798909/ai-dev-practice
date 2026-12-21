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

  it('StatusTag 應正確顯示各領域業務狀態中文、支援自訂 label 且不誤命中原型鏈鍵名', () => {
    const active = mount(StatusTag, {
      props: { status: 'ACTIVE', showCode: true },
      global: { plugins: [ElementPlus] },
    })
    expect(active.text()).toBe('啟用中（ACTIVE）')

    const customActive = mount(StatusTag, {
      props: { status: 'ACTIVE', label: '在職' },
      global: { plugins: [ElementPlus] },
    })
    expect(customActive.text()).toBe('在職')
    expect(customActive.find('.el-tag--success').exists()).toBe(true)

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

    const prototypeKey = mount(StatusTag, {
      props: { status: 'toString' },
      global: { plugins: [ElementPlus] },
    })
    expect(prototypeKey.text()).toBe('toString')
    expect(prototypeKey.find('.el-tag--info').exists()).toBe(true)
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

  it('PermissionGuard 應採 Fail-Closed 策略，完整驗證 code、anyOf、空值與複合條件', () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const authStore = useAuthStore(pinia)
    authStore.user = {
      id: 2,
      username: 'hr-staff',
      status: 'ACTIVE',
      roles: ['HR_STAFF'],
      permissions: ['employee:self', 'employee:read', 'employee:write'],
    }

    const slots = { default: '<span>允許存取</span>', fallback: '<span>無權限</span>' }
    const mountGuard = (props?: { code?: string; anyOf?: readonly string[] }) =>
      mount(PermissionGuard, {
        props,
        slots,
        global: { plugins: [pinia] },
      })

    // code 有權限 / 無權限
    expect(mountGuard({ code: 'employee:read' }).text()).toBe('允許存取')
    expect(mountGuard({ code: 'system:admin' }).text()).toBe('無權限')

    // anyOf 有權限 / 無權限
    expect(mountGuard({ anyOf: ['system:admin', 'employee:read'] }).text()).toBe('允許存取')
    expect(mountGuard({ anyOf: ['system:admin', 'employee:dept'] }).text()).toBe('無權限')

    // Fail-Closed：未傳任何 prop、傳空字串或空陣列一律拒絕
    expect(mountGuard().text()).toBe('無權限')
    expect(mountGuard({ code: '' }).text()).toBe('無權限')
    expect(mountGuard({ anyOf: [] }).text()).toBe('無權限')

    // 同時傳入 code 與 anyOf 時必須兩者皆滿足
    expect(
      mountGuard({ code: 'employee:read', anyOf: ['employee:self', 'system:admin'] }).text(),
    ).toBe('允許存取')
    expect(mountGuard({ code: 'employee:read', anyOf: ['system:admin'] }).text()).toBe('無權限')
    expect(mountGuard({ code: 'system:admin', anyOf: ['employee:read'] }).text()).toBe('無權限')
  })

  it('ThemeToggleButton 點擊應即時切換 html.dark 類別', async () => {
    const wrapper = mount(ThemeToggleButton, {
      global: { plugins: [ElementPlus] },
    })

    expect(document.documentElement.classList.contains('dark')).toBe(false)
    await wrapper.get('[data-testid="theme-toggle-btn"]').trigger('click')
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    wrapper.unmount()
  })
})
