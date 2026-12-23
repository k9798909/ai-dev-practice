<script setup lang="ts">
import { View } from '@element-plus/icons-vue'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { departmentsApi, type DepartmentNode } from '@/api/departments'
import { formatLeaveRange, leavesApi, type LeaveRequestItem, type LeaveStatus } from '@/api/leaves'
import DataTableCard from '@/components/common/DataTableCard.vue'
import FilterBar from '@/components/common/FilterBar.vue'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'

const route = useRoute()
const router = useRouter()
const metadataStore = useMetadataStore()

interface DepartmentOption {
  id: number
  label: string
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

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    status: undefined as string | undefined,
    leaveType: undefined as string | undefined,
    departmentId: undefined as string | undefined,
    startDateFrom: undefined as string | undefined,
    endDateTo: undefined as string | undefined,
    keyword: undefined as string | undefined,
  },
  defaultPage: 1,
  defaultSize: 20,
})

const loading = ref(false)
const items = ref<LeaveRequestItem[]>([])
const total = ref(0)
const departmentOptions = ref<DepartmentOption[]>([])

const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))
const leaveStatusOptions = computed(() => metadataStore.getOptions('leave_status'))

function getLeaveTypeLabel(code: string): string {
  return metadataStore.getParamLabel('leave_type', code)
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
    const parsedDeptId = filters.departmentId ? Number(filters.departmentId) : undefined
    const res = await leavesApi.listHrLeaves({
      status: (filters.status as LeaveStatus | undefined) || undefined,
      leaveType: filters.leaveType || undefined,
      departmentId: parsedDeptId && Number.isFinite(parsedDeptId) ? parsedDeptId : undefined,
      startDateFrom: filters.startDateFrom || undefined,
      endDateTo: filters.endDateTo || undefined,
      keyword: filters.keyword || undefined,
      page: page.value,
      size: size.value,
    })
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

function openDetail(item: LeaveRequestItem): void {
  void router.push({
    path: `/leaves/${item.id}`,
    query: { returnTo: route.fullPath },
  })
}

onMounted(async () => {
  await Promise.all([
    metadataStore.fetchParamGroups(['leave_type', 'leave_status']),
    loadDepartments(),
  ])
  await load()
})
</script>

<template>
  <PageContainer title="假單查詢" description="人資唯讀檢視全公司請假單紀錄與簽核結果">
    <FilterBar :loading="loading" @search="handleSearch" @reset="handleReset">
      <el-select v-model="filters.status" clearable placeholder="全部狀態" class="w-36">
        <el-option
          v-for="opt in leaveStatusOptions"
          :key="opt.key"
          :label="opt.label"
          :value="opt.key"
        />
      </el-select>
      <el-select v-model="filters.leaveType" clearable placeholder="全部假別" class="w-36">
        <el-option
          v-for="opt in leaveTypeOptions"
          :key="opt.key"
          :label="opt.label"
          :value="opt.key"
        />
      </el-select>
      <el-select v-model="filters.departmentId" clearable filterable placeholder="全部部門" class="w-48">
        <el-option
          v-for="opt in departmentOptions"
          :key="opt.id"
          :label="opt.label"
          :value="String(opt.id)"
        />
      </el-select>
      <el-input
        v-model="filters.keyword"
        clearable
        placeholder="單號、員工或事由"
        class="w-48"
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
      <el-table-column prop="requestNo" label="單號" width="170" />
      <el-table-column prop="employeeName" label="申請人" width="110" />
      <el-table-column prop="departmentName" label="部門" width="140" />
      <el-table-column label="假別" width="90">
        <template #default="{ row }">{{ getLeaveTypeLabel(row.leaveType) }}</template>
      </el-table-column>
      <el-table-column label="請假區間" min-width="220">
        <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
      </el-table-column>
      <el-table-column prop="totalDays" label="天數" width="80" align="right" />
      <el-table-column label="狀態" width="105" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" group="leave_status" />
        </template>
      </el-table-column>
      <el-table-column prop="reviewerName" label="簽核主管" width="110" />
      <el-table-column label="操作" width="100" fixed="right" align="right">
        <template #default="{ row }">
          <el-button link type="primary" :icon="View" @click="openDetail(row)">明細</el-button>
        </template>
      </el-table-column>
      </el-table>
    </DataTableCard>
  </PageContainer>
</template>
