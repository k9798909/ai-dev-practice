<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import {
  formatLeaveRange,
  leavesApi,
  type LeaveRequestItem,
  type LeaveStatus,
} from '@/api/leaves'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useConfirmAction } from '@/composables/useConfirmAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'

const route = useRoute()
const router = useRouter()
const metadataStore = useMetadataStore()

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    status: undefined as string | undefined,
    leaveType: undefined as string | undefined,
    keyword: undefined as string | undefined,
  },
  defaultPage: 1,
  defaultSize: 20,
})

const loading = ref(false)
const items = ref<LeaveRequestItem[]>([])
const total = ref(0)

const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))
const leaveStatusOptions = computed(() => metadataStore.getOptions('leave_status'))

function getLeaveTypeLabel(code: string): string {
  return metadataStore.getParamLabel('leave_type', code)
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await leavesApi.listMyLeaves({
      status: (filters.status as LeaveStatus | undefined) || undefined,
      leaveType: filters.leaveType || undefined,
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

function goCreate(): void {
  void router.push('/leaves/new')
}

function openDetail(item: LeaveRequestItem): void {
  void router.push({
    path: `/leaves/${item.id}`,
    query: { returnTo: route.fullPath },
  })
}

const cancelAction = useConfirmAction(
  {
    title: '確認撤回請假單',
    message: '確定要撤回這張待審核請假單嗎？撤回後不可恢復。',
    confirmButtonText: '確定撤回',
    type: 'warning',
    successMessage: '已撤回請假單',
  },
  async (item: LeaveRequestItem) => {
    await leavesApi.cancelLeave(item.id, { version: item.version })
    await load()
  },
)

const cancelLoading = cancelAction.loading

async function handleCancel(item: LeaveRequestItem): Promise<void> {
  await cancelAction.execute(item)
}

onMounted(async () => {
  await metadataStore.fetchParamGroups(['leave_type', 'leave_status'])
  await load()
})
</script>

<template>
  <PageContainer title="我的請假單" description="送出請假申請、檢視簽核進度或撤回待審核假單">
    <template #actions>
      <el-button type="primary" data-test="open-create-leave" @click="goCreate">
        新增請假單
      </el-button>
    </template>

    <el-form inline class="mb-4" @submit.prevent="handleSearch">
      <el-form-item label="狀態">
        <el-select v-model="filters.status" clearable placeholder="全部狀態" class="w-36">
          <el-option
            v-for="opt in leaveStatusOptions"
            :key="opt.key"
            :label="opt.label"
            :value="opt.key"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="假別">
        <el-select v-model="filters.leaveType" clearable placeholder="全部假別" class="w-36">
          <el-option
            v-for="opt in leaveTypeOptions"
            :key="opt.key"
            :label="opt.label"
            :value="opt.key"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="關鍵字">
        <el-input v-model="filters.keyword" clearable placeholder="單號或事由" class="w-48" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查詢</el-button>
        <el-button @click="handleReset">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="items" border stripe>
      <el-table-column prop="requestNo" label="單號" width="170" />
      <el-table-column label="假別" width="100">
        <template #default="{ row }">{{ getLeaveTypeLabel(row.leaveType) }}</template>
      </el-table-column>
      <el-table-column label="請假區間" min-width="220">
        <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
      </el-table-column>
      <el-table-column prop="totalDays" label="天數" width="80" align="right" />
      <el-table-column label="狀態" width="110" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" group="leave_status" />
        </template>
      </el-table-column>
      <el-table-column label="送出時間" width="170">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">明細</el-button>
          <el-button
            v-if="row.status === 'PENDING'"
            link
            type="danger"
            :loading="cancelLoading"
            @click="handleCancel(row)"
          >
            撤回
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="mt-4 flex justify-end">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>
  </PageContainer>
</template>
