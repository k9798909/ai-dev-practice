<script setup lang="ts">
import { ArrowLeft } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'

import {
  LEAVE_PERIOD_LABELS,
  leavesApi,
  type CreateLeavePayload,
  type LeaveBalanceItem,
  type LeavePeriod,
} from '@/api/leaves'
import PageContainer from '@/components/common/PageContainer.vue'
import { useFormAction } from '@/composables/useFormAction'
import { useMetadataStore } from '@/stores/metadata'

const router = useRouter()
const metadataStore = useMetadataStore()

const form = reactive<CreateLeavePayload>({
  leaveType: 'ANNUAL',
  startDate: '',
  startPeriod: 'FULL',
  endDate: '',
  endPeriod: 'FULL',
  reason: '',
})

const leaveTypeOptions = computed(() => metadataStore.getOptions('leave_type'))
const myBalances = ref<LeaveBalanceItem[]>([])
const activeBalanceYear = computed(() => {
  if (form.startDate && /^\d{4}-\d{2}-\d{2}$/.test(form.startDate)) {
    return Number(form.startDate.slice(0, 4))
  }
  return new Date().getFullYear()
})
const selectedBalance = computed(() =>
  myBalances.value.find((item) => item.leaveType === form.leaveType) ?? null,
)
const isSingleDay = computed(() =>
  Boolean(form.startDate && form.endDate && form.startDate === form.endDate),
)

async function loadMyBalances(year: number): Promise<void> {
  try {
    myBalances.value = await leavesApi.listMyBalances(year)
  } catch {
    myBalances.value = []
  }
}

watch(activeBalanceYear, (year) => {
  void loadMyBalances(year)
})

const periodOptions: { value: LeavePeriod; label: string }[] = [
  { value: 'FULL', label: LEAVE_PERIOD_LABELS.FULL },
  { value: 'AM', label: LEAVE_PERIOD_LABELS.AM },
  { value: 'PM', label: LEAVE_PERIOD_LABELS.PM },
]

function handleStartPeriodChange(val: LeavePeriod): void {
  if (isSingleDay.value) {
    form.endPeriod = val
  }
}

function goBack(): void {
  void router.push('/leaves')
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
  const created = await leavesApi.createLeave(payload)
  ElMessage.success('已送出請假單')
  await router.push(`/leaves/${created.id}`)
})

onMounted(async () => {
  await Promise.all([
    metadataStore.fetchParamGroups(['leave_type']),
    loadMyBalances(activeBalanceYear.value),
  ])
  const firstType = leaveTypeOptions.value[0]?.key
  if (firstType) {
    form.leaveType = firstType
  }
})
</script>

<template>
  <PageContainer title="新增請假單" description="填寫假別、起訖日期時段與事由，送出後交由部門主管簽核">
    <template #actions>
      <el-button :icon="ArrowLeft" @click="goBack">返回我的請假單</el-button>
    </template>

    <div class="space-y-6">
      <el-card shadow="never" class="sh-surface-card">
        <template #header>
          <span class="font-medium">申請資訊</span>
        </template>

        <el-alert
          type="info"
          :closable="false"
          class="mb-6"
          title="天數由後端自動計算並排除週六與週日（未含國定假日），最小單位為 0.5 天。"
        />
        <el-alert
          v-if="createAction.errorMessage.value"
          type="error"
          :closable="false"
          class="mb-6"
          :title="createAction.errorMessage.value"
        />

        <el-form label-position="top" @submit.prevent="createAction.execute()">
          <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
            <el-form-item label="假別" :error="createAction.fieldErrors.value.leaveType" required>
              <el-select v-model="form.leaveType" class="w-full" placeholder="請選擇假別">
                <el-option
                  v-for="opt in leaveTypeOptions"
                  :key="opt.key"
                  :label="opt.label"
                  :value="opt.key"
                />
              </el-select>
            </el-form-item>
            <div class="flex items-end pb-4 text-sm text-slate-600">
              <span v-if="selectedBalance">
                {{ selectedBalance.year }} 年剩餘可用：
                <strong :class="selectedBalance.remainingDays <= 0 ? 'text-rose-600' : 'text-emerald-600'">
                  {{ selectedBalance.remainingDays }} 天
                </strong>
                （核給 {{ selectedBalance.entitledDays }}／已用 {{ selectedBalance.usedDays }}／待審 {{ selectedBalance.pendingDays }}）
              </span>
              <span v-else class="text-slate-400">此年度假別未設定額度上限</span>
            </div>

            <el-form-item label="起始日期" :error="createAction.fieldErrors.value.startDate" required>
              <el-date-picker
                v-model="form.startDate"
                type="date"
                value-format="YYYY-MM-DD"
                class="w-full"
                placeholder="選擇起始日期"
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

            <el-form-item label="結束日期" :error="createAction.fieldErrors.value.endDate" required>
              <el-date-picker
                v-model="form.endDate"
                type="date"
                value-format="YYYY-MM-DD"
                class="w-full"
                placeholder="選擇結束日期"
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

          <el-divider />

          <el-form-item label="請假事由" :error="createAction.fieldErrors.value.reason" required>
            <el-input
              v-model="form.reason"
              type="textarea"
              :rows="5"
              maxlength="500"
              show-word-limit
              placeholder="請簡述請假原因"
            />
          </el-form-item>

          <div class="sh-card-footer">
            <el-button @click="goBack">取消</el-button>
            <el-button type="primary" native-type="submit" :loading="createAction.loading.value">
              送出申請
            </el-button>
          </div>
        </el-form>
      </el-card>
    </div>
  </PageContainer>
</template>
