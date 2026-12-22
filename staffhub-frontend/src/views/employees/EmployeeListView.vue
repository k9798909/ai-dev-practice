<script setup lang="ts">
import { Edit, Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'

import { departmentsApi, type DepartmentNode } from '@/api/departments'
import {
  employeesApi,
  EMPLOYMENT_STATUS_META,
  type EmployeeDetail,
  type EmployeeListItem,
  type EmploymentStatus,
} from '@/api/employees'
import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import PermissionGuard from '@/components/common/PermissionGuard.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useAuthStore } from '@/stores/auth'
import { useMetadataStore } from '@/stores/metadata'
import { formatDate } from '@/utils/date'
import EmployeeFormDialog from './EmployeeFormDialog.vue'
import EmployeeStatusDialog from './EmployeeStatusDialog.vue'

interface FlatDeptOption {
  id: number
  label: string
}

const authStore = useAuthStore()
const metadataStore = useMetadataStore()
const statusOptions = computed(() => {
  const dict = metadataStore.getOptions('employee_status')
  if (dict.length > 0) {
    return dict.map((opt) => ({ value: opt.key, label: opt.label }))
  }
  return Object.entries(EMPLOYMENT_STATUS_META).map(([value, meta]) => ({
    value,
    label: meta.label,
  }))
})
const canReadAllEmployees = computed(() =>
  authStore.hasPermission(PERMISSION_CODES.EMPLOYEE_READ),
)
const canWriteEmployees = computed(() =>
  authStore.hasPermission(PERMISSION_CODES.EMPLOYEE_WRITE),
)

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    keyword: '' as string | undefined,
    departmentId: undefined as string | undefined,
    includeSubDepartments: 'true' as string | undefined,
    employmentStatus: undefined as string | undefined,
  },
})

const total = ref(0)
const rows = ref<EmployeeListItem[]>([])
const departmentOptions = ref<FlatDeptOption[]>([])

const formDialogVisible = ref(false)
const formMode = ref<'create' | 'edit'>('create')
const editingEmployee = ref<EmployeeDetail | null>(null)

const statusDialogVisible = ref(false)
const statusTarget = ref<EmployeeListItem | null>(null)

function flattenDepartments(nodes: DepartmentNode[], depth = 0): FlatDeptOption[] {
  const result: FlatDeptOption[] = []
  for (const node of nodes) {
    const indent = depth > 0 ? `${'　'.repeat(depth)}└ ` : ''
    result.push({ id: node.id, label: `${indent}${node.name}` })
    if (node.children.length > 0) {
      result.push(...flattenDepartments(node.children, depth + 1))
    }
  }
  return result
}

const { loading, execute: loadEmployees } = useAsyncAction(async () => {
  const deptId = filters.departmentId ? Number.parseInt(filters.departmentId, 10) : undefined
  const res = await employeesApi.listEmployees({
    keyword: filters.keyword?.trim() || undefined,
    departmentId: Number.isFinite(deptId) ? deptId : undefined,
    includeSubDepartments: filters.includeSubDepartments !== 'false',
    employmentStatus: (filters.employmentStatus || undefined) as EmploymentStatus | undefined,
    page: page.value,
    size: size.value,
  })
  rows.value = res.items
  total.value = res.total
})

async function loadDepartmentFilter(): Promise<void> {
  const tree = await departmentsApi.getDepartmentTree(false)
  departmentOptions.value = flattenDepartments(tree)
}

function handleSearch(): void {
  page.value = 1
  void syncToUrl()
  void loadEmployees()
}

function handleReset(): void {
  void resetFilters()
  void loadEmployees()
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage
  void syncToUrl()
  void loadEmployees()
}

function openCreateDialog(): void {
  formMode.value = 'create'
  editingEmployee.value = null
  formDialogVisible.value = true
}

async function openEditDialog(row: EmployeeListItem): Promise<void> {
  const detail = await employeesApi.getEmployeeById(row.id)
  formMode.value = 'edit'
  editingEmployee.value = detail
  formDialogVisible.value = true
}

function openStatusDialog(row: EmployeeListItem): void {
  statusTarget.value = row
  statusDialogVisible.value = true
}

function handleSaved(): void {
  ElMessage.success('員工資料已儲存')
  void loadEmployees()
}

function handleStatusSaved(): void {
  ElMessage.success('在職狀態已更新')
  void loadEmployees()
}

onMounted(() => {
  void loadDepartmentFilter()
  void loadEmployees()
  void metadataStore.fetchParamGroups(['employee_status']).catch(() => {})
})
</script>

<template>
  <PageContainer
    title="員工管理"
    :subtitle="
      canReadAllEmployees
        ? '查詢全公司員工主檔、維護基本資料與在職狀態。'
        : '唯讀檢視您所管轄組織單位及其子單位的員工清單。'
    "
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadEmployees">重新整理</el-button>
      <PermissionGuard :code="PERMISSION_CODES.EMPLOYEE_WRITE">
        <el-button
          type="primary"
          :icon="Plus"
          data-testid="btn-create-employee"
          @click="openCreateDialog"
        >
          新增員工
        </el-button>
      </PermissionGuard>
    </template>

    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center gap-3">
        <el-input
          v-model="filters.keyword"
          placeholder="搜尋編號、姓名、信箱或職稱"
          clearable
          class="w-64"
          data-testid="input-employee-keyword"
          @keyup.enter="handleSearch"
        />

        <el-select
          v-model="filters.departmentId"
          placeholder="全部門"
          clearable
          filterable
          class="w-48"
        >
          <el-option
            v-for="opt in departmentOptions"
            :key="opt.id"
            :label="opt.label"
            :value="String(opt.id)"
          />
        </el-select>

        <el-checkbox
          v-model="filters.includeSubDepartments"
          true-value="true"
          false-value="false"
          label="含子單位"
        />

        <el-select
          v-model="filters.employmentStatus"
          placeholder="全部狀態"
          clearable
          class="w-36"
        >
          <el-option
            v-for="opt in statusOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>

        <el-button type="primary" :icon="Search" data-testid="btn-search-employees" @click="handleSearch">
          查詢
        </el-button>
        <el-button @click="handleReset">重設</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe data-testid="employee-table">
        <el-table-column prop="employeeNo" label="員工編號" width="160">
          <template #default="{ row }">
            <span class="sh-mono-code">{{ row.employeeNo }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="fullName" label="姓名" min-width="110" />

        <el-table-column prop="departmentName" label="所屬組織" min-width="130" />

        <el-table-column prop="jobTitle" label="職稱" width="110" />

        <el-table-column prop="email" label="公司信箱" min-width="200" />

        <el-table-column label="帳號" width="110">
          <template #default="{ row }">
            <span class="sh-mono-code text-xs">{{ row.username ?? '未綁定' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="狀態" width="110">
          <template #default="{ row }">
            <StatusTag
              group="employee_status"
              :status="row.employmentStatus"
              :label="EMPLOYMENT_STATUS_META[row.employmentStatus as EmploymentStatus].label"
              size="small"
            />
          </template>
        </el-table-column>

        <el-table-column label="到職日期" width="120">
          <template #default="{ row }">
            {{ formatDate(row.hireDate) }}
          </template>
        </el-table-column>

        <el-table-column v-if="canWriteEmployees" label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :icon="Edit"
              data-testid="btn-edit-employee"
              @click="openEditDialog(row)"
            >
              編輯
            </el-button>
            <el-button
              link
              type="warning"
              data-testid="btn-status-employee"
              @click="openStatusDialog(row)"
            >
              狀態
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="mt-4 flex justify-end">
        <el-pagination
          v-model:current-page="page"
          :page-size="size"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <EmployeeFormDialog
      v-model="formDialogVisible"
      :mode="formMode"
      :employee="editingEmployee"
      @saved="handleSaved"
    />

    <EmployeeStatusDialog
      v-model="statusDialogVisible"
      :employee="statusTarget"
      @saved="handleStatusSaved"
    />
  </PageContainer>
</template>
