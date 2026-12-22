<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'

import {
  formatLeaveRange,
  leavesApi,
  type LeaveRequestItem,
  type LeaveStatus,
} from '@/api/leaves'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useFormAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'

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

const detailVisible = ref(false)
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
  selectedItem.value = item
  detailVisible.value = true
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
        <el-input v-model="filters.keyword" clearable placeholder="單號、員工或事由" class="w-48" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查詢</el-button>
        <el-button @click="handleReset">重置</el-button>
      </el-form-item>
    </el-form>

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
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">明細</el-button>
          <template v-if="row.status === 'PENDING'">
            <el-button link type="success" @click="openReview(row, 'approve')">核准</el-button>
            <el-button link type="danger" @click="openReview(row, 'reject')">退回</el-button>
          </template>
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

    <el-dialog
      v-model="reviewDialogVisible"
      :title="reviewMode === 'approve' ? '核准請假單' : '退回請假單'"
      width="460px"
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
        <div class="flex justify-end gap-2">
          <el-button @click="reviewDialogVisible = false">取消</el-button>
          <el-button
            :type="reviewMode === 'approve' ? 'success' : 'danger'"
            native-type="submit"
            :loading="reviewAction.loading.value"
          >
            {{ reviewMode === 'approve' ? '確認核准' : '確認退回' }}
          </el-button>
        </div>
      </el-form>
    </el-dialog>

    <el-drawer v-model="detailVisible" title="請假單明細" size="480px">
      <el-descriptions v-if="selectedItem" :column="1" border>
        <el-descriptions-item label="單號">{{ selectedItem.requestNo }}</el-descriptions-item>
        <el-descriptions-item label="申請人">
          {{ selectedItem.employeeName }}（{{ selectedItem.employeeNo }}）
        </el-descriptions-item>
        <el-descriptions-item label="部門">{{ selectedItem.departmentName }}</el-descriptions-item>
        <el-descriptions-item label="假別">
          {{ getLeaveTypeLabel(selectedItem.leaveType) }}
        </el-descriptions-item>
        <el-descriptions-item label="請假區間">
          {{ formatLeaveRange(selectedItem) }}
        </el-descriptions-item>
        <el-descriptions-item label="總天數">{{ selectedItem.totalDays }} 天</el-descriptions-item>
        <el-descriptions-item label="狀態">
          <StatusTag :status="selectedItem.status" group="leave_status" />
        </el-descriptions-item>
        <el-descriptions-item label="請假事由">{{ selectedItem.reason }}</el-descriptions-item>
        <el-descriptions-item label="送出時間">
          {{ formatDateTime(selectedItem.createdAt) }}
        </el-descriptions-item>
        <el-descriptions-item label="簽核主管">
          {{ selectedItem.reviewerName || '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="簽核意見">
          {{ selectedItem.reviewComment || '—' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </PageContainer>
</template>
