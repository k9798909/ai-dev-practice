<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'

import {
  LEAVE_PERIOD_LABELS,
  formatLeaveRange,
  leavesApi,
  type CreateLeavePayload,
  type LeavePeriod,
  type LeaveRequestItem,
  type LeaveStatus,
} from '@/api/leaves'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useConfirmAction } from '@/composables/useConfirmAction'
import { useFormAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'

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

const createVisible = ref(false)
const detailVisible = ref(false)
const selectedItem = ref<LeaveRequestItem | null>(null)

const form = reactive<CreateLeavePayload>({
  leaveType: 'ANNUAL',
  startDate: '',
  startPeriod: 'FULL',
  endDate: '',
  endPeriod: 'FULL',
  reason: '',
})

const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))
const leaveStatusOptions = computed(() => metadataStore.getOptions('leave_status'))
const isSingleDay = computed(() => Boolean(form.startDate && form.endDate && form.startDate === form.endDate))

const periodOptions: { value: LeavePeriod; label: string }[] = [
  { value: 'FULL', label: LEAVE_PERIOD_LABELS.FULL },
  { value: 'AM', label: LEAVE_PERIOD_LABELS.AM },
  { value: 'PM', label: LEAVE_PERIOD_LABELS.PM },
]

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

function openCreate(): void {
  const firstType = leaveTypeOptions.value[0]?.key ?? 'ANNUAL'
  form.leaveType = firstType
  form.startDate = ''
  form.startPeriod = 'FULL'
  form.endDate = ''
  form.endPeriod = 'FULL'
  form.reason = ''
  createAction.reset()
  createVisible.value = true
}

function handleStartPeriodChange(val: LeavePeriod): void {
  if (isSingleDay.value) {
    form.endPeriod = val
  }
}

const createAction = useFormAction(async () => {
  const payload: CreateLeavePayload = {
    leaveType: form.leaveType,
    startDate: form.startDate,
    startPeriod: form.startPeriod,
    endDate: form.endDate,
    endPeriod: isSingleDay.value ? form.startPeriod : form.endPeriod,
    reason: form.reason.trim(),
  }
  await leavesApi.createLeave(payload)
  ElMessage.success('已送出請假單')
  createVisible.value = false
  await load()
})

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

function openDetail(item: LeaveRequestItem): void {
  selectedItem.value = item
  detailVisible.value = true
}

onMounted(async () => {
  await metadataStore.fetchParamGroups(['leave_type', 'leave_status'])
  await load()
})
</script>

<template>
  <PageContainer title="我的請假單" description="送出請假申請、檢視簽核進度或撤回待審核假單">
    <template #actions>
      <el-button type="primary" data-test="open-create-leave" @click="openCreate">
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

    <el-drawer v-model="createVisible" title="新增請假單" size="480px">
      <el-alert
        type="info"
        :closable="false"
        class="mb-4"
        title="天數自動排除週六與週日（未含國定假日），最小單位為 0.5 天。"
      />
      <el-alert
        v-if="createAction.errorMessage.value"
        type="error"
        :closable="false"
        class="mb-4"
        :title="createAction.errorMessage.value"
      />
      <el-form label-position="top" @submit.prevent="createAction.execute()">
        <el-form-item label="假別" :error="createAction.fieldErrors.value.leaveType" required>
          <el-select v-model="form.leaveType" class="w-full">
            <el-option
              v-for="opt in leaveTypeOptions"
              :key="opt.key"
              :label="opt.label"
              :value="opt.key"
            />
          </el-select>
        </el-form-item>
        <div class="grid grid-cols-2 gap-3">
          <el-form-item label="起始日期" :error="createAction.fieldErrors.value.startDate" required>
            <el-date-picker
              v-model="form.startDate"
              type="date"
              value-format="YYYY-MM-DD"
              class="w-full"
            />
          </el-form-item>
          <el-form-item label="起始時段" :error="createAction.fieldErrors.value.startPeriod" required>
            <el-select v-model="form.startPeriod" class="w-full" @change="handleStartPeriodChange">
              <el-option
                v-for="opt in periodOptions"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
          </el-form-item>
        </div>
        <div class="grid grid-cols-2 gap-3">
          <el-form-item label="結束日期" :error="createAction.fieldErrors.value.endDate" required>
            <el-date-picker
              v-model="form.endDate"
              type="date"
              value-format="YYYY-MM-DD"
              class="w-full"
            />
          </el-form-item>
          <el-form-item label="結束時段" :error="createAction.fieldErrors.value.endPeriod" required>
            <el-select v-model="form.endPeriod" :disabled="isSingleDay" class="w-full">
              <el-option
                v-for="opt in periodOptions"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="請假事由" :error="createAction.fieldErrors.value.reason" required>
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="請簡述請假原因"
          />
        </el-form-item>
        <div class="flex justify-end gap-2">
          <el-button @click="createVisible = false">取消</el-button>
          <el-button type="primary" native-type="submit" :loading="createAction.loading.value">
            送出申請
          </el-button>
        </div>
      </el-form>
    </el-drawer>

    <el-drawer v-model="detailVisible" title="請假單明細" size="480px">
      <el-descriptions v-if="selectedItem" :column="1" border>
        <el-descriptions-item label="單號">{{ selectedItem.requestNo }}</el-descriptions-item>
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
        <el-descriptions-item label="簽核主管">
          {{ selectedItem.reviewerName || '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="簽核時間">
          {{ selectedItem.reviewedAt ? formatDateTime(selectedItem.reviewedAt) : '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="簽核意見">
          {{ selectedItem.reviewComment || '—' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </PageContainer>
</template>
