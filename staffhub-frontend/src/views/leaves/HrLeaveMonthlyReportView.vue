<script setup lang="ts">
import { Download, View } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

import { departmentsApi, type DepartmentNode } from '@/api/departments'
import {
  leavesApi,
  type LeaveMonthlyReportItem,
  type LeaveMonthlyReportLeaveTypeOption,
  type LeaveMonthlyReportSummary,
  type LeaveReportAttendanceFilter,
} from '@/api/leaves'
import DataTableCard from '@/components/common/DataTableCard.vue'
import FilterBar from '@/components/common/FilterBar.vue'
import PageContainer from '@/components/common/PageContainer.vue'
import { useUrlListQuery } from '@/composables/useUrlListQuery'

interface DepartmentOption {
  id: number
  label: string
}

function getCurrentMonth(): string {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  return `${year}-${month}`
}

function flattenDepartments(nodes: DepartmentNode[], prefix = ''): DepartmentOption[] {
  const options: DepartmentOption[] = []
  for (const node of nodes) {
    const label = prefix ? `${prefix} / ${node.name}` : node.name
    options.push({ id: node.id, label })
    if (node.children && node.children.length > 0) {
      options.push(...flattenDepartments(node.children, label))
    }
  }
  return options
}

function formatDays(value: number | undefined): string {
  if (!value) {
    return '0'
  }
  return Number.isInteger(value) ? String(value) : String(Number(value.toFixed(1)))
}

function getEmploymentStatusLabel(status: LeaveMonthlyReportItem['employmentStatus']): string {
  switch (status) {
    case 'ACTIVE':
      return '在職'
    case 'ON_LEAVE':
      return '留職停薪'
    case 'RESIGNED':
      return '已離職'
  }
}

function getMonthDateRange(month: string): { startDateFrom: string; endDateTo: string } {
  const [yearStr, monthStr] = month.split('-')
  const year = Number(yearStr)
  const monthNum = Number(monthStr)
  const lastDay = new Date(year, monthNum, 0).getDate()
  return {
    startDateFrom: `${month}-01`,
    endDateTo: `${month}-${String(lastDay).padStart(2, '0')}`,
  }
}

function extractFilename(contentDisposition: string, fallbackMonth: string): string {
  const utf8Match = /filename\*=UTF-8''([^;\n]+)/i.exec(contentDisposition)
  if (utf8Match?.[1]) {
    return decodeURIComponent(utf8Match[1])
  }
  const plainMatch = /filename="?([^";\n]+)"?/i.exec(contentDisposition)
  if (plainMatch?.[1]) {
    return plainMatch[1]
  }
  return `leave-monthly-report-${fallbackMonth}.csv`
}

const router = useRouter()

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    month: getCurrentMonth(),
    departmentId: undefined as string | undefined,
    keyword: undefined as string | undefined,
    attendance: 'ALL' as LeaveReportAttendanceFilter,
  },
  defaultPage: 1,
  defaultSize: 20,
})

const loading = ref(false)
const exporting = ref(false)
const departmentOptions = ref<DepartmentOption[]>([])
const leaveTypes = ref<LeaveMonthlyReportLeaveTypeOption[]>([])
const items = ref<LeaveMonthlyReportItem[]>([])
const total = ref(0)
const summary = ref<LeaveMonthlyReportSummary>({
  month: getCurrentMonth(),
  totalEmployees: 0,
  employeesWithLeave: 0,
  employeesWithoutLeave: 0,
  totalApprovedDays: 0,
  totalPendingDays: 0,
})

function buildQueryParams() {
  const parsedDeptId = filters.departmentId ? Number(filters.departmentId) : undefined
  return {
    month: filters.month || getCurrentMonth(),
    departmentId: parsedDeptId && Number.isFinite(parsedDeptId) ? parsedDeptId : undefined,
    keyword: filters.keyword || undefined,
    attendance: (filters.attendance as LeaveReportAttendanceFilter) || 'ALL',
  }
}

async function loadDepartments(): Promise<void> {
  try {
    const tree = await departmentsApi.getDepartmentTree(false)
    departmentOptions.value = flattenDepartments(tree)
  } catch {
    departmentOptions.value = []
  }
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await leavesApi.getMonthlyReport({
      ...buildQueryParams(),
      page: page.value,
      size: size.value,
    })
    summary.value = res.summary
    leaveTypes.value = res.leaveTypes
    items.value = res.items
    total.value = res.total
  } finally {
    loading.value = false
  }
}

async function handleSearch(): Promise<void> {
  page.value = 1
  await syncToUrl()
  await load()
}

async function handleReset(): Promise<void> {
  await resetFilters()
  filters.month = getCurrentMonth()
  filters.attendance = 'ALL'
  await syncToUrl()
  await load()
}

async function handlePageChange(nextPage: number): Promise<void> {
  page.value = nextPage
  await syncToUrl()
  await load()
}

async function handleSizeChange(nextSize: number): Promise<void> {
  size.value = nextSize
  page.value = 1
  await syncToUrl()
  await load()
}

async function handleExportCsv(): Promise<void> {
  exporting.value = true
  try {
    const params = buildQueryParams()
    const { blob, contentDisposition } = await leavesApi.exportMonthlyReportCsv(params)
    const filename = extractFilename(contentDisposition, params.month)
    const url = URL.createObjectURL(blob)
    try {
      const link = document.createElement('a')
      link.href = url
      link.download = filename
      document.body.appendChild(link)
      link.click()
      link.remove()
    } finally {
      URL.revokeObjectURL(url)
    }
    ElMessage.success('已開始下載 CSV 月報')
  } finally {
    exporting.value = false
  }
}

function openEmployeeLeaves(item: LeaveMonthlyReportItem): void {
  const { startDateFrom, endDateTo } = getMonthDateRange(summary.value.month)
  void router.push({
    path: '/hr/leaves',
    query: {
      keyword: item.employeeNo,
      startDateFrom,
      endDateTo,
    },
  })
}

onMounted(async () => {
  await Promise.all([loadDepartments(), load()])
})
</script>

<template>
  <PageContainer
    title="請假月報"
    description="依月份即時統計全公司或指定部門員工請假天數（跨月自動拆算、排除週末，未含國定假日）"
  >
    <template #actions>
      <el-button type="primary" :icon="Download" :loading="exporting" @click="handleExportCsv">
        匯出 CSV
      </el-button>
    </template>

    <div class="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-5">
      <el-card shadow="never">
        <div class="text-xs text-[var(--el-text-color-secondary)]">統計人數</div>
        <div class="mt-1 text-2xl font-semibold text-[var(--el-text-color-primary)]">
          {{ summary.totalEmployees }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-[var(--el-text-color-secondary)]">有請假人數</div>
        <div class="mt-1 text-2xl font-semibold text-[var(--el-color-primary)]">
          {{ summary.employeesWithLeave }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-[var(--el-text-color-secondary)]">無請假人數</div>
        <div class="mt-1 text-2xl font-semibold text-[var(--el-color-success)]">
          {{ summary.employeesWithoutLeave }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-[var(--el-text-color-secondary)]">已核准總天數</div>
        <div class="mt-1 text-2xl font-semibold text-[var(--el-text-color-primary)]">
          {{ formatDays(summary.totalApprovedDays) }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-[var(--el-text-color-secondary)]">待審中天數</div>
        <div class="mt-1 text-2xl font-semibold text-[var(--el-color-warning)]">
          {{ formatDays(summary.totalPendingDays) }}
        </div>
      </el-card>
    </div>

    <FilterBar :loading="loading" @search="handleSearch" @reset="handleReset">
      <el-date-picker
        v-model="filters.month"
        type="month"
        format="YYYY-MM"
        value-format="YYYY-MM"
        :clearable="false"
        placeholder="選擇月份"
        class="!w-36"
      />
      <el-select v-model="filters.departmentId" clearable filterable placeholder="全部部門" class="w-52">
        <el-option
          v-for="opt in departmentOptions"
          :key="opt.id"
          :label="opt.label"
          :value="String(opt.id)"
        />
      </el-select>
      <el-select v-model="filters.attendance" placeholder="出勤分類" class="w-36">
        <el-option label="全部人員" value="ALL" />
        <el-option label="有請假" value="HAS_LEAVE" />
        <el-option label="無請假" value="NO_LEAVE" />
      </el-select>
      <el-input
        v-model="filters.keyword"
        clearable
        placeholder="工號或姓名"
        class="w-44"
        @keyup.enter="handleSearch"
      />
    </FilterBar>

    <DataTableCard
      v-model:page="page"
      v-model:size="size"
      :total="total"
      @page-change="handlePageChange"
      @size-change="handleSizeChange"
    >
      <el-table v-loading="loading" :data="items" border stripe>
        <el-table-column prop="employeeNo" label="工號" width="110" fixed="left" />
        <el-table-column prop="employeeName" label="姓名" width="110" fixed="left" />
        <el-table-column prop="departmentName" label="部門" min-width="140" />
        <el-table-column label="狀態" width="90" align="center">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="
                row.employmentStatus === 'ACTIVE'
                  ? 'success'
                  : row.employmentStatus === 'ON_LEAVE'
                    ? 'warning'
                    : 'info'
              "
            >
              {{ getEmploymentStatusLabel(row.employmentStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="已核准(天)" width="105" align="right">
          <template #default="{ row }">
            <span
              :class="
                row.approvedTotalDays > 0
                  ? 'font-semibold text-[var(--el-color-primary)]'
                  : 'text-[var(--el-text-color-placeholder)]'
              "
            >
              {{ formatDays(row.approvedTotalDays) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column
          v-for="type in leaveTypes"
          :key="type.key"
          :label="type.label"
          width="85"
          align="right"
        >
          <template #default="{ row }">
            <span
              :class="
                (row.daysByType[type.key] ?? 0) > 0
                  ? 'text-[var(--el-text-color-primary)]'
                  : 'text-[var(--el-text-color-placeholder)]'
              "
            >
              {{ formatDays(row.daysByType[type.key]) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="待審中(天)" width="100" align="right">
          <template #default="{ row }">
            <span
              :class="
                row.pendingDays > 0
                  ? 'font-medium text-[var(--el-color-warning)]'
                  : 'text-[var(--el-text-color-placeholder)]'
              "
            >
              {{ formatDays(row.pendingDays) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right" align="right">
          <template #default="{ row }">
            <div class="sh-table-actions">
              <el-button link type="primary" :icon="View" @click="openEmployeeLeaves(row)">
                明細
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </DataTableCard>
  </PageContainer>
</template>
