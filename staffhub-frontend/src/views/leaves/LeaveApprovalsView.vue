<script setup lang="ts">
import { Check, Close, View } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { formatLeaveRange, leavesApi, type LeaveRequestItem, type LeaveStatus } from '@/api/leaves'
import DataTableCard from '@/components/common/DataTableCard.vue'
import FilterBar from '@/components/common/FilterBar.vue'
import FormDialog from '@/components/common/FormDialog.vue'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useFormAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'

const route = useRoute()
const router = useRouter()
const metadataStore = useMetadataStore()

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    status: 'PENDING' as string | undefined,
    leaveType: undefined as string | undefined,
    keyword: undefined as string | undefined,
  },
  defaultPage: 1,
  defaultSize: 20,
})

const loading = ref(false)
const items = ref<LeaveRequestItem[]>([])
const total = ref(0)

const reviewDialogVisible = ref(false)
const reviewMode = ref<'approve' | 'reject'>('approve')
const reviewComment = ref('')
const selectedItem = ref<LeaveRequestItem | null>(null)

const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))
const leaveStatusOptions = computed(() => metadataStore.getOptions('leave_status'))

function getLeaveTypeLabel(code: string): string {
  return metadataStore.getParamLabel('leave_type', code)
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await leavesApi.listApprovals({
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

function openReview(item: LeaveRequestItem, mode: 'approve' | 'reject'): void {
  selectedItem.value = item
  reviewMode.value = mode
  reviewComment.value = ''
  reviewAction.reset()
  reviewDialogVisible.value = true
}

function openDetail(item: LeaveRequestItem): void {
  void router.push({
    path: `/leaves/${item.id}`,
    query: { returnTo: route.fullPath },
  })
}

const reviewAction = useFormAction(async () => {
  if (!selectedItem.value) {
    return
  }
  const comment = reviewComment.value.trim()
  if (reviewMode.value === 'approve') {
    await leavesApi.approveLeave(selectedItem.value.id, {
      version: selectedItem.value.version,
      reviewComment: comment || undefined,
    })
    ElMessage.success('已核准請假單')
  } else {
    await leavesApi.rejectLeave(selectedItem.value.id, {
      version: selectedItem.value.version,
      reviewComment: comment,
    })
    ElMessage.success('已退回請假單')
  }
  reviewDialogVisible.value = false
  await load()
})

onMounted(async () => {
  await metadataStore.fetchParamGroups(['leave_type', 'leave_status'])
  await load()
})
</script>

<template>
  <PageContainer title="請假簽核" description="檢視管轄組織子樹下屬之待簽核與歷史請假單">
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
      <el-table-column label="操作" width="230" fixed="right" align="right">
        <template #default="{ row }">
          <el-button link type="primary" :icon="View" @click="openDetail(row)">明細</el-button>
          <template v-if="row.status === 'PENDING'">
            <el-button link type="primary" :icon="Check" @click="openReview(row, 'approve')">
              核准
            </el-button>
            <el-button link type="danger" :icon="Close" @click="openReview(row, 'reject')">
              退回
            </el-button>
          </template>
        </template>
      </el-table-column>
      </el-table>
    </DataTableCard>

    <FormDialog
      v-model="reviewDialogVisible"
      :title="reviewMode === 'approve' ? '核准請假單' : '退回請假單'"
      width="460px"
      :loading="reviewAction.loading.value"
      :confirm-text="reviewMode === 'approve' ? '確認核准' : '確認退回'"
      :confirm-type="reviewMode === 'approve' ? 'primary' : 'danger'"
      @confirm="reviewAction.execute()"
    >
      <el-alert
        v-if="reviewAction.errorMessage.value"
        type="error"
        :closable="false"
        class="mb-4"
        :title="reviewAction.errorMessage.value"
      />
      <el-form label-position="top" @submit.prevent="reviewAction.execute()">
        <el-form-item
          label="簽核意見"
          :required="reviewMode === 'reject'"
          :error="reviewAction.fieldErrors.value.reviewComment"
        >
          <el-input
            v-model="reviewComment"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            :placeholder="reviewMode === 'reject' ? '退回時必須填寫原因' : '選填'"
          />
        </el-form-item>
      </el-form>
    </FormDialog>
  </PageContainer>
</template>
