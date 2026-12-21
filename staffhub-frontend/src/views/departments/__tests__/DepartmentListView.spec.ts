import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { ApiClientError } from '@/api/client'
import {
  departmentsApi,
  type DepartmentDetail,
  type DepartmentNode,
} from '@/api/departments'
import { API_STATUS, PERMISSION_CODES, type CurrentUser } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import DepartmentFormDialog from '../DepartmentFormDialog.vue'
import DepartmentListView from '../DepartmentListView.vue'

const MOCK_TREE: DepartmentNode[] = [
  {
    id: 1,
    code: 'HQ',
    name: '總公司',
    unitType: 'COMPANY',
    parentId: null,
    status: 'ACTIVE',
    version: 0,
    createdAt: '2026-12-17T10:00:00',
    updatedAt: '2026-12-17T10:00:00',
    children: [
      {
        id: 2,
        code: 'HR-DIV',
        name: '人資處',
        unitType: 'DIVISION',
        parentId: 1,
        status: 'ACTIVE',
        version: 1,
        createdAt: '2026-12-17T10:01:00',
        updatedAt: '2026-12-17T10:05:00',
        children: [
          {
            id: 3,
            code: 'HR-REC',
            name: '招募組',
            unitType: 'TEAM',
            parentId: 2,
            status: 'ACTIVE',
            version: 0,
            createdAt: '2026-12-17T10:02:00',
            updatedAt: '2026-12-17T10:02:00',
            children: [],
          },
        ],
      },
    ],
  },
]

const MOCK_HQ_DETAIL: DepartmentDetail = {
  id: 1,
  code: 'HQ',
  name: '總公司',
  unitType: 'COMPANY',
  parentId: null,
  parentName: null,
  status: 'ACTIVE',
  version: 0,
  createdAt: '2026-12-17T10:00:00',
  updatedAt: '2026-12-17T10:00:00',
}

const MOCK_HR_DIV_DETAIL: DepartmentDetail = {
  id: 2,
  code: 'HR-DIV',
  name: '人資處',
  unitType: 'DIVISION',
  parentId: 1,
  parentName: '總公司',
  status: 'ACTIVE',
  version: 1,
  createdAt: '2026-12-17T10:01:00',
  updatedAt: '2026-12-17T10:05:00',
}

const EMPLOYEE_USER: CurrentUser = {
  id: 4,
  username: 'employee',
  status: 'ACTIVE',
  roles: ['EMPLOYEE'],
  permissions: [PERMISSION_CODES.EMPLOYEE_SELF],
}

const HR_USER: CurrentUser = {
  id: 2,
  username: 'hr-manager',
  status: 'ACTIVE',
  roles: ['HR_MANAGER'],
  permissions: [
    PERMISSION_CODES.EMPLOYEE_SELF,
    PERMISSION_CODES.EMPLOYEE_READ,
    PERMISSION_CODES.EMPLOYEE_WRITE,
    PERMISSION_CODES.DEPARTMENT_READ,
    PERMISSION_CODES.DEPARTMENT_MANAGE,
  ],
}

async function mountDepartmentPage(user: CurrentUser) {
  const pinia = createPinia()
  setActivePinia(pinia)

  const authStore = useAuthStore(pinia)
  authStore.user = user
  authStore.initialized = true

  const wrapper = mount(DepartmentListView, {
    global: {
      plugins: [pinia, ElementPlus],
    },
  })
  await flushPromises()
  return { wrapper, pinia }
}

describe('組織架構頁面與表單彈窗（Spec-003）', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(departmentsApi, 'getDepartmentTree').mockResolvedValue(MOCK_TREE)
    vi.spyOn(departmentsApi, 'getDepartmentById').mockImplementation(async (id) =>
      id === 2 ? MOCK_HR_DIV_DETAIL : MOCK_HQ_DETAIL,
    )
    vi.spyOn(departmentsApi, 'listDepartmentManagers').mockResolvedValue([])
  })

  it('無 department:manage 權限的一般員工僅見唯讀組織樹與詳情，隱藏管理操作與停用開關', async () => {
    const { wrapper } = await mountDepartmentPage(EMPLOYEE_USER)

    expect(departmentsApi.getDepartmentTree).toHaveBeenCalledWith(false)
    expect(wrapper.find('[data-testid="tree-node-HQ"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="tree-node-HR-DIV"]').exists()).toBe(true)
    expect(wrapper.get('[data-testid="detail-name"]').text()).toBe('總公司')
    expect(wrapper.get('[data-testid="detail-code"]').text()).toBe('HQ')

    // 隱藏所有管理按鈕與「顯示已停用單位」開關
    expect(wrapper.find('[data-testid="btn-create-company"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="toggle-include-inactive"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="btn-create-child"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="btn-edit-department"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="btn-deactivate-department"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('具 department:manage 權限者可見管理操作，停用時經 useConfirmAction 二次確認並自動刷新組織樹', async () => {
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const statusSpy = vi.spyOn(departmentsApi, 'updateDepartmentStatus').mockResolvedValue({
      ...MOCK_HQ_DETAIL,
      status: 'INACTIVE',
      version: 1,
    })

    const { wrapper } = await mountDepartmentPage(HR_USER)

    expect(wrapper.find('[data-testid="btn-create-company"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="toggle-include-inactive"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="btn-create-child"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="btn-edit-department"]').exists()).toBe(true)

    await wrapper.get('[data-testid="btn-deactivate-department"]').trigger('click')
    await flushPromises()

    expect(confirmSpy).toHaveBeenCalledTimes(1)
    expect(statusSpy).toHaveBeenCalledWith(1, { status: 'INACTIVE', version: 0 })
    // 初始載入 1 次 + 停用成功刷新 1 次
    expect(departmentsApi.getDepartmentTree).toHaveBeenCalledTimes(2)
    wrapper.unmount()
  })

  it('DepartmentFormDialog 新增送出遇後端 status=02 驗證錯誤時應自動映射欄位錯誤', async () => {
    const createSpy = vi.spyOn(departmentsApi, 'createDepartment').mockRejectedValueOnce(
      new ApiClientError({
        httpStatus: 200,
        status: API_STATUS.VALIDATION_ERROR,
        message: '輸入參數驗證失敗',
        errors: [{ field: 'code', message: '組織代碼格式不正確' }],
        traceId: 'trace-dept-02',
      }),
    )

    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(DepartmentFormDialog, {
      props: {
        modelValue: true,
        mode: 'create',
        initialUnitType: 'COMPANY',
        initialParentId: null,
        treeNodes: MOCK_TREE,
      },
      global: {
        plugins: [pinia, ElementPlus],
        stubs: {
          ElDialog: {
            props: ['modelValue'],
            template: '<div v-if="modelValue"><slot /><slot name="footer" /></div>',
          },
          ElSelect: {
            props: ['modelValue'],
            template: '<select data-testid="department-parent-select"><slot /></select>',
          },
          ElOption: {
            props: ['label', 'value'],
            template: '<option :value="value">{{ label }}</option>',
          },
        },
      },
    })
    await flushPromises()

    await wrapper.get('[data-testid="department-code-input"]').setValue('bad!')
    await wrapper.get('[data-testid="department-name-input"]').setValue('測試公司')
    await wrapper.get('[data-testid="department-submit-btn"]').trigger('click')
    await flushPromises()

    expect(createSpy).toHaveBeenCalledWith({
      code: 'bad!',
      name: '測試公司',
      unitType: 'COMPANY',
      parentId: null,
    })
    await vi.waitFor(() => {
      expect(wrapper.text()).toContain('組織代碼格式不正確')
    })
    wrapper.unmount()
  })

  it('DepartmentFormDialog 編輯模式應送出 version 且不含 unitType，成功後觸發 saved 事件', async () => {
    const updatedDetail: DepartmentDetail = {
      ...MOCK_HR_DIV_DETAIL,
      name: '人力資源處',
      version: 2,
    }
    const updateSpy = vi
      .spyOn(departmentsApi, 'updateDepartment')
      .mockResolvedValueOnce(updatedDetail)

    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(DepartmentFormDialog, {
      props: {
        modelValue: true,
        mode: 'edit',
        department: MOCK_HR_DIV_DETAIL,
        treeNodes: MOCK_TREE,
      },
      global: {
        plugins: [pinia, ElementPlus],
        stubs: {
          ElDialog: {
            props: ['modelValue'],
            template: '<div v-if="modelValue"><slot /><slot name="footer" /></div>',
          },
          ElSelect: {
            props: ['modelValue'],
            template: '<select data-testid="department-parent-select"><slot /></select>',
          },
          ElOption: {
            props: ['label', 'value'],
            template: '<option :value="value">{{ label }}</option>',
          },
        },
      },
    })
    await flushPromises()

    await wrapper.get('[data-testid="department-name-input"]').setValue('人力資源處')
    await wrapper.get('[data-testid="department-submit-btn"]').trigger('click')
    await flushPromises()

    expect(updateSpy).toHaveBeenCalledWith(2, {
      code: 'HR-DIV',
      name: '人力資源處',
      parentId: 1,
      version: 1,
    })
    expect(wrapper.emitted('saved')?.[0]).toEqual([updatedDetail])
    wrapper.unmount()
  })
})
