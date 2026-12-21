import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import {
  adminApi,
  type AdminUserDetail,
  type AdminUserListItem,
  type PermissionItem,
  type RoleWithPermissions,
} from '@/api/admin'
import { PERMISSION_CODES } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import RolePermissionView from '../RolePermissionView.vue'
import UserListView from '../UserListView.vue'

const MOCK_ROLES: RoleWithPermissions[] = [
  {
    id: 1,
    code: 'EMPLOYEE',
    name: '一般員工',
    description: '一般內部員工',
    permissionCodes: [PERMISSION_CODES.EMPLOYEE_SELF],
    updatedAt: '2026-12-20T10:00:00',
  },
  {
    id: 2,
    code: 'MANAGER',
    name: '各級主管',
    description: '各級組織主管',
    permissionCodes: [PERMISSION_CODES.EMPLOYEE_SELF, PERMISSION_CODES.EMPLOYEE_DEPT],
    updatedAt: '2026-12-20T10:00:00',
  },
  {
    id: 4,
    code: 'IT_ADMIN',
    name: '資訊系統管理員',
    description: '資訊系統管理員',
    permissionCodes: [PERMISSION_CODES.EMPLOYEE_SELF, PERMISSION_CODES.SYSTEM_ADMIN],
    updatedAt: '2026-12-20T10:00:00',
  },
]

const MOCK_PERMISSIONS: PermissionItem[] = [
  { id: 1, code: PERMISSION_CODES.EMPLOYEE_SELF, name: '員工自助查詢', module: 'employee' },
  { id: 2, code: PERMISSION_CODES.EMPLOYEE_DEPT, name: '主管檢視管轄員工', module: 'employee' },
  { id: 3, code: PERMISSION_CODES.EMPLOYEE_READ, name: '全公司員工主檔查詢', module: 'employee' },
  { id: 4, code: PERMISSION_CODES.EMPLOYEE_WRITE, name: '全公司員工主檔維護', module: 'employee' },
  { id: 5, code: PERMISSION_CODES.DEPARTMENT_READ, name: '組織部門架構查詢', module: 'department' },
  { id: 6, code: PERMISSION_CODES.DEPARTMENT_MANAGE, name: '組織部門與主管管理', module: 'department' },
  { id: 7, code: PERMISSION_CODES.SYSTEM_ADMIN, name: '系統帳號與權限管理', module: 'auth' },
]

const MOCK_USERS: AdminUserListItem[] = [
  {
    id: 1,
    username: 'it-admin',
    status: 'ACTIVE',
    roles: ['IT_ADMIN'],
    employee: null,
    lastLoginAt: '2026-12-20T09:00:00',
    version: 0,
    createdAt: '2026-12-01T09:00:00',
    updatedAt: '2026-12-20T09:00:00',
  },
  {
    id: 2,
    username: 'wang.ming',
    status: 'ACTIVE',
    roles: ['EMPLOYEE'],
    employee: {
      id: 10,
      employeeNo: 'EMP-20260101-001',
      fullName: '王大明',
      departmentName: '研發組',
    },
    lastLoginAt: null,
    version: 2,
    createdAt: '2026-12-02T09:00:00',
    updatedAt: '2026-12-20T09:00:00',
  },
]

function setupAdminPinia() {
  const pinia = createPinia()
  setActivePinia(pinia)
  const authStore = useAuthStore(pinia)
  authStore.user = {
    id: 1,
    username: 'it-admin',
    status: 'ACTIVE',
    roles: ['IT_ADMIN'],
    permissions: [PERMISSION_CODES.EMPLOYEE_SELF, PERMISSION_CODES.SYSTEM_ADMIN],
  }
  authStore.initialized = true
  return pinia
}

describe('Spec-005 系統帳號與角色權限管理頁面', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('UserListView 應載入帳號清單、標記自身帳號不可停用，並支援停用其他帳號', async () => {
    vi.spyOn(adminApi, 'listRoles').mockResolvedValue(MOCK_ROLES)
    const listUsersSpy = vi.spyOn(adminApi, 'listUsers').mockResolvedValue({
      items: MOCK_USERS,
      page: 1,
      size: 20,
      total: 2,
      totalPages: 1,
    })
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const updateStatusSpy = vi.spyOn(adminApi, 'updateUserStatus').mockResolvedValue({
      ...MOCK_USERS[1]!,
      status: 'DISABLED',
      version: 3,
      permissions: [PERMISSION_CODES.EMPLOYEE_SELF],
    } as AdminUserDetail)

    const pinia = setupAdminPinia()
    const wrapper = mount(UserListView, {
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()

    expect(listUsersSpy).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('it-admin')
    expect(wrapper.text()).toContain('wang.ming')
    expect(wrapper.text()).toContain('王大明')

    // 自身帳號停用按鈕必須為 disabled
    const selfDisableBtn = wrapper.get('[data-testid="btn-user-disable-1"]')
    expect(selfDisableBtn.attributes('disabled')).toBeDefined()

    // 點擊停用其他帳號應呼叫 updateUserStatus 並帶上正確樂觀鎖 version
    const targetDisableBtn = wrapper.get('[data-testid="btn-user-disable-2"]')
    await targetDisableBtn.trigger('click')
    await flushPromises()

    expect(updateStatusSpy).toHaveBeenCalledWith(2, {
      status: 'DISABLED',
      version: 2,
    })
    wrapper.unmount()
  })

  it('RolePermissionView 應以左右主從＋模組分組呈現，鎖定 IT_ADMIN 的 system:admin，並支援切換角色與儲存權限', async () => {
    vi.spyOn(adminApi, 'listRoles').mockResolvedValue(
      MOCK_ROLES.map((r) => ({ ...r, permissionCodes: [...r.permissionCodes] })),
    )
    vi.spyOn(adminApi, 'listPermissions').mockResolvedValue(MOCK_PERMISSIONS)
    const updateRoleSpy = vi.spyOn(adminApi, 'updateRolePermissions').mockResolvedValue({
      ...MOCK_ROLES[1]!,
      permissionCodes: [
        PERMISSION_CODES.EMPLOYEE_SELF,
        PERMISSION_CODES.EMPLOYEE_DEPT,
        PERMISSION_CODES.DEPARTMENT_MANAGE,
      ],
    })

    const pinia = setupAdminPinia()
    const wrapper = mount(RolePermissionView, {
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()

    // 切換左側角色至 IT_ADMIN，確認 system:admin checkbox 必為 disabled（防系統鎖死）
    await wrapper.get('[data-testid="role-item-IT_ADMIN"]').trigger('click')
    await flushPromises()
    const adminSystemAdminInput = wrapper
      .get('[data-testid="perm-IT_ADMIN-system:admin"]')
      .find('input[type="checkbox"]')
    expect(adminSystemAdminInput.attributes('disabled')).toBeDefined()

    // 切換至 MANAGER，依模組分組勾選 department:manage 並儲存
    await wrapper.get('[data-testid="role-item-MANAGER"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="perm-module-department"]').exists()).toBe(true)

    const mgrDeptCheckbox = wrapper
      .get('[data-testid="perm-MANAGER-department:manage"]')
      .find('input[type="checkbox"]')
    await mgrDeptCheckbox.setValue(true)
    await flushPromises()

    const saveManagerBtn = wrapper.get('[data-testid="btn-save-role-MANAGER"]')
    expect(saveManagerBtn.attributes('disabled')).toBeUndefined()
    await saveManagerBtn.trigger('click')
    await flushPromises()

    expect(updateRoleSpy).toHaveBeenCalledWith(
      2,
      expect.arrayContaining([
        PERMISSION_CODES.EMPLOYEE_SELF,
        PERMISSION_CODES.EMPLOYEE_DEPT,
        PERMISSION_CODES.DEPARTMENT_MANAGE,
      ]),
    )
    wrapper.unmount()
  })
})
