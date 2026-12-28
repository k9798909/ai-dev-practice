<script setup lang="ts">
import { Edit, Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'

import { departmentsApi, type DepartmentNode } from '@/api/departments'
import { employeesApi, type EmployeeListItem } from '@/api/employees'
import {
  LEAVE_BALANCE_CHANGE_LABELS,
  leavesApi,
  type LeaveBalanceChangeType,
  type LeaveBalanceItem,
  type LeaveBalanceLogItem,
} from '@/api/leaves'
import { PERMISSION_CODES } from '@/api/types'
import FormDialog from '@/components/common/FormDialog.vue'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useFormAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useAuthStore } from '@/stores/auth'
import { useMetadataStore } from '@/stores/metadata'

const authStore = useAuthStore()
const metadataStore = useMetadataStore()

const canManage = computed(() => authStore.hasPermission(PERMISSION_CODES.LEAVE_MANAGE))
const currentYear = new Date().getFullYear()
const yearOptions = computed(() => [currentYear - 1, currentYear, currentYear + 1])
const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))

interface DeptOption {
  id: number
  label: string
}

const deptOptions = ref<DeptOption[]>([])
const employeeOptions = ref<EmployeeListItem[]>([])

function flattenDepartments(nodes: DepartmentNode[], depth = 0): DeptOption[] {
  const result: DeptOption[] = []
  for (const node of nodes) {
    result.push({ id: node.id, label: `${'　'.repeat(depth)}${node.name}` })
    if (node.children?.length) {
      result.push(...flattenDepartments(node.children, depth + 1))
    }
  }
  return result
}

const listQuery = useUrlListQuery({
  defaults: {
    year: String(currentYear),
    departmentId: '',
    leaveType: '',
    keyword: '',
  },
})

const loading = ref(false)
const items = ref<LeaveBalanceItem[]>([])
const total = ref(0)

async function fetchList(): Promise<void> {
  loading.value = true
  try {
    const res = await leavesApi.listHrBalances({
      year: listQuery.filters.year ? Number(listQuery.filters.year) : currentYear,
      departmentId: listQuery.filters.departmentId ? Number(listQuery.filters.departmentId) : undefined,
      leaveType: listQuery.filters.leaveType || undefined,
      keyword: listQuery.filters.keyword || undefined,
      page: listQuery.page.value,
      size: listQuery.size.value,
    })
    items.value = res.items
    total.value = res.total
  } finally {
    loading.value = false
  }
}

function handleSearch(): void {
  listQuery.page.value = 1
  void listQuery.syncToUrl()
  void fetchList()
}

function handleReset(): void {
  void listQuery.resetFilters()
  void fetchList()
}

function handlePageChange(page: number): void {
  listQuery.page.value = page
  void listQuery.syncToUrl()
  void fetchList()
}

function handleSizeChange(size: number): void {
  listQuery.size.value = size
  listQuery.page.value = 1
  void listQuery.syncToUrl()
  void fetchList()
}

// 單筆調整 / 新增 Dialog
const adjustVisible = ref(false)
const adjustIsEdit = ref(false)
const adjustForm = reactive({
  employeeId: undefined as number | undefined,
  year: currentYear,
  leaveType: 'ANNUAL',
  entitledDays: 0,
  reason: '',
  expectedVersion: undefined as number | undefined,
})

function openCreateAdjust(): void {
  adjustIsEdit.value = false
  adjustForm.employeeId = undefined
  adjustForm.year = listQuery.filters.year ? Number(listQuery.filters.year) : currentYear
  adjustForm.leaveType = leaveTypeOptions.value[0]?.key ?? 'ANNUAL'
  adjustForm.entitledDays = 0
  adjustForm.reason = ''
  adjustForm.expectedVersion = undefined
  adjustVisible.value = true
  void ensureEmployeeOptions()
}

function openEditAdjust(row: LeaveBalanceItem): void {
  adjustIsEdit.value = true
  adjustForm.employeeId = row.employeeId
  adjustForm.year = row.year
  adjustForm.leaveType = row.leaveType
  adjustForm.entitledDays = row.entitledDays
  adjustForm.reason = ''
  adjustForm.expectedVersion = row.version
  adjustVisible.value = true
}

async function ensureEmployeeOptions(): Promise<void> {
  if (employeeOptions.value.length > 0) return
  const res = await employeesApi.listEmployees({ page: 1, size: 100 })
  employeeOptions.value = res.items
}

const adjustAction = useFormAction(async () => {
  if (!adjustForm.employeeId) {
    throw new Error('請選擇員工')
  }
  await leavesApi.adjustBalance({
    employeeId: adjustForm.employeeId,
    year: adjustForm.year,
    leaveType: adjustForm.leaveType,
    entitledDays: adjustForm.entitledDays,
    reason: adjustForm.reason.trim(),
    expectedVersion: adjustForm.expectedVersion,
  })
  ElMessage.success(adjustIsEdit.value ? '已調整假別額度' : '已新增假別額度')
  adjustVisible.value = false
  await fetchList()
})

// 批次初始化 Dialog
const batchVisible = ref(false)
const batchForm = reactive({
  year: currentYear,
  leaveType: 'ANNUAL',
  defaultEntitledDays: 7,
  departmentId: undefined as number | undefined,
  reason: '',
})

function openBatchInit(): void {
  batchForm.year = listQuery.filters.year ? Number(listQuery.filters.year) : currentYear
  batchForm.leaveType = leaveTypeOptions.value[0]?.key ?? 'ANNUAL'
  batchForm.defaultEntitledDays = 7
  batchForm.departmentId = undefined
  batchForm.reason = ''
  batchVisible.value = true
}

const batchAction = useFormAction(async () => {
  const res = await leavesApi.batchInitBalances({
    year: batchForm.year,
    leaveType: batchForm.leaveType,
    defaultEntitledDays: batchForm.defaultEntitledDays,
    departmentId: batchForm.departmentId,
    reason: batchForm.reason.trim() || undefined,
  })
  ElMessage.success(`批次初始化完成：新增 ${res.createdCount} 筆，略過 ${res.skippedCount} 筆`)
  batchVisible.value = false
  await fetchList()
})

// 異動流水 Dialog
const logsVisible = ref(false)
const logsLoading = ref(false)
const logsTarget = ref<LeaveBalanceItem | null>(null)
const logs = ref<LeaveBalanceLogItem[]>([])

async function openLogs(row: LeaveBalanceItem): Promise<void> {
  logsTarget.value = row
  logsVisible.value = true
  logsLoading.value = true
  try {
    const res = await leavesApi.listHrBalanceLogs(row.id, { page: 1, size: 50 })
    logs.value = res.items
  } finally {
    logsLoading.value = false
  }
}

function formatDateTime(val: string | null): string {
  return val ? val.replace('T', ' ').slice(0, 19) : '-'
}

onMounted(async () => {
  const [, tree] = await Promise.all([
    metadataStore.fetchParamGroups(['leave_type']),
    departmentsApi.getDepartmentTree().catch(() => []),
  ])
  deptOptions.value = flattenDepartments(tree)
  await fetchList()
})
</script>

<template>
  <PageContainer title="假別額度管理" description="查詢全公司年度假別額度，支援單筆核給調整、年度批次初始化與異動流水對帳">
    <template #actions>
      <template v-if="canManage">
        <el-button @click="openBatchInit">年度批次初始化</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreateAdjust">單筆核給額度</el-button>
      </template>
    </template>

    <el-card shadow="never" class="sh-surface-card mb-4">
      <el-form inline class="flex flex-wrap gap-2" @submit.prevent="handleSearch">
        <el-form-item label="年度">
          <el-select v-model="listQuery.filters.year" class="w-28" @change="handleSearch">
            <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="String(y)" />
          </el-select>
        </el-form-item>
        <el-form-item label="部門">
          <el-select v-model="listQuery.filters.departmentId" clearable class="w-44" placeholder="全部部門">
            <el-option v-for="dept in deptOptions" :key="dept.id" :label="dept.label" :value="String(dept.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="假別">
          <el-select v-model="listQuery.filters.leaveType" clearable class="w-32" placeholder="全部假別">
            <el-option v-for="opt in leaveTypeOptions" :key="opt.key" :label="opt.label" :value="opt.key" />
          </el-select>
        </el-form-item>
        <el-form-item label="員工">
          <el-input v-model="listQuery.filters.keyword" clearable class="w-44" placeholder="員編或姓名" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" native-type="submit">查詢</el-button>
          <el-button :icon="Refresh" @click="handleReset">重設</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="sh-surface-card">
      <el-table v-loading="loading" :data="items" stripe empty-text="查無符合條件的假別額度紀錄">
        <el-table-column prop="employeeNo" label="員編" width="110" />
        <el-table-column prop="employeeName" label="姓名" width="120" />
        <el-table-column prop="departmentName" label="部門" min-width="140" />
        <el-table-column prop="year" label="年度" width="80" align="center" />
        <el-table-column label="假別" width="100" align="center">
          <template #default="{ row }">
            <StatusTag group="leave_type" :value="row.leaveType" />
          </template>
        </el-table-column>
        <el-table-column prop="entitledDays" label="核給" width="90" align="right" />
        <el-table-column prop="usedDays" label="已核准" width="90" align="right" />
        <el-table-column prop="pendingDays" label="待審中" width="90" align="right" />
        <el-table-column label="剩餘可用" width="100" align="right">
          <template #default="{ row }">
            <span :class="row.remainingDays <= 0 ? 'font-semibold text-rose-600' : 'font-semibold text-emerald-600'">
              {{ row.remainingDays }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canManage" link type="primary" :icon="Edit" @click="openEditAdjust(row)">
              調整
            </el-button>
            <el-button link type="info" @click="openLogs(row)">流水</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="total > 0" class="mt-4 flex justify-end">
        <el-pagination
          :current-page="listQuery.page.value"
          :page-size="listQuery.size.value"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <!-- 單筆核給 / 調整 -->
    <FormDialog
      v-model="adjustVisible"
      :title="adjustIsEdit ? '調整假別額度' : '單筆核給假別額度'"
      :loading="adjustAction.loading.value"
      :error-message="adjustAction.errorMessage.value"
      @submit="adjustAction.execute()"
    >
      <el-form label-position="top">
        <el-form-item label="員工" required>
          <el-select
            v-model="adjustForm.employeeId"
            :disabled="adjustIsEdit"
            filterable
            class="w-full"
            placeholder="請選擇員工"
          >
            <el-option
              v-for="emp in employeeOptions"
              :key="emp.id"
              :label="`${emp.employeeNo} ${emp.fullName}`"
              :value="emp.id"
            />
          </el-select>
        </el-form-item>
        <div class="grid grid-cols-2 gap-4">
          <el-form-item label="年度" required>
            <el-input-number v-model="adjustForm.year" :disabled="adjustIsEdit" :min="2000" :max="2100" class="w-full" />
          </el-form-item>
          <el-form-item label="假別" required>
            <el-select v-model="adjustForm.leaveType" :disabled="adjustIsEdit" class="w-full">
              <el-option v-for="opt in leaveTypeOptions" :key="opt.key" :label="opt.label" :value="opt.key" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="核給總天數（0.5 天粒度）" required>
          <el-input-number v-model="adjustForm.entitledDays" :min="0" :step="0.5" :precision="1" class="w-full" />
        </el-form-item>
        <el-form-item label="核給／調整原因" required>
          <el-input v-model="adjustForm.reason" type="textarea" :rows="3" maxlength="300" show-word-limit />
        </el-form-item>
      </el-form>
    </FormDialog>

    <!-- 批次初始化 -->
    <FormDialog
      v-model="batchVisible"
      title="年度批次初始化假別額度"
      :loading="batchAction.loading.value"
      :error-message="batchAction.errorMessage.value"
      @submit="batchAction.execute()"
    >
      <el-alert
        type="info"
        :closable="false"
        class="mb-4"
        title="僅針對尚無額度紀錄的在職員工建立開帳額度，已存在紀錄將自動略過不覆蓋。"
      />
      <el-form label-position="top">
        <div class="grid grid-cols-2 gap-4">
          <el-form-item label="年度" required>
            <el-input-number v-model="batchForm.year" :min="2000" :max="2100" class="w-full" />
          </el-form-item>
          <el-form-item label="假別" required>
            <el-select v-model="batchForm.leaveType" class="w-full">
              <el-option v-for="opt in leaveTypeOptions" :key="opt.key" :label="opt.label" :value="opt.key" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="預設核給天數" required>
          <el-input-number v-model="batchForm.defaultEntitledDays" :min="0" :step="0.5" :precision="1" class="w-full" />
        </el-form-item>
        <el-form-item label="適用部門（留空表示全公司）">
          <el-select v-model="batchForm.departmentId" clearable class="w-full" placeholder="全公司">
            <el-option v-for="dept in deptOptions" :key="dept.id" :label="dept.label" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="備註原因（選填）">
          <el-input v-model="batchForm.reason" maxlength="300" show-word-limit placeholder="例如：2026 年度開帳核給" />
        </el-form-item>
      </el-form>
    </FormDialog>

    <!-- 異動流水 -->
    <el-dialog
      v-model="logsVisible"
      :title="`異動流水：${logsTarget ? `${logsTarget.employeeName}（${logsTarget.year}）` : ''}`"
      width="780px"
    >
      <el-table v-loading="logsLoading" :data="logs" stripe empty-text="尚無異動紀錄">
        <el-table-column prop="createdAt" label="時間" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="類型" width="95">
          <template #default="{ row }">
            {{ LEAVE_BALANCE_CHANGE_LABELS[row.changeType as LeaveBalanceChangeType] ?? row.changeType }}
          </template>
        </el-table-column>
        <el-table-column prop="deltaDays" label="異動" width="80" align="right" />
        <el-table-column label="異動後（核給/已用/預佔）" width="180" align="center">
          <template #default="{ row }">
            {{ row.entitledAfter }} / {{ row.usedAfter }} / {{ row.pendingAfter }}
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
        <el-table-column prop="createdByName" label="操作者" width="100" />
      </el-table>
    </el-dialog>
  </PageContainer>
</template>
