<script setup lang="ts">
import { ArrowLeft } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { formatLeaveRange, leavesApi, type LeaveRequestItem } from '@/api/leaves'
import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useConfirmAction } from '@/composables/useConfirmAction'
import { useFormAction } from '@/composables/useFormAction'
import { sanitizeRedirectPath } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const metadataStore = useMetadataStore()

const loading = ref(false)
const item = ref<LeaveRequestItem | null>(null)
const loadError = ref('')

const reviewDialogVisible = ref(false)
const reviewMode = ref<'approve' | 'reject'>('approve')
const reviewComment = ref('')

const leaveId = computed(() => Number(route.params.id))
const returnPath = computed(() => {
  const raw = typeof route.query.returnTo === 'string' ? route.query.returnTo : ''
  return sanitizeRedirectPath(raw || '/leaves')
})

const canApprove = computed(
  () =>
    item.value?.status === 'PENDING' &&
    authStore.hasPermission(PERMISSION_CODES.LEAVE_APPROVE),
)
const canCancel = computed(
  () =>
    item.value?.status === 'PENDING' &&
    authStore.hasPermission(PERMISSION_CODES.LEAVE_SELF),
)

const isFromApprovals = computed(() => returnPath.value.startsWith('/leaves/approvals'))

function getLeaveTypeLabel(code: string): string {
  return metadataStore.getParamLabel('leave_type', code)
}

function goBack(): void {
  void router.push(returnPath.value)
}

async function loadDetail(): Promise<void> {
  if (!Number.isInteger(leaveId.value) || leaveId.value <= 0) {
    loadError.value = '無效的請假單 ID'
    item.value = null
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    item.value = await leavesApi.getById(leaveId.value)
  } catch {
    item.value = null
    loadError.value = '查無此請假單，或您無權限檢視。'
  } finally {
    loading.value = false
  }
}

const cancelAction = useConfirmAction(
  {
    title: '確認撤回請假單',
    message: '確定要撤回這張待審核請假單嗎？撤回後不可恢復。',
    confirmButtonText: '確定撤回',
    type: 'warning',
    successMessage: '已撤回請假單',
  },
  async () => {
    if (!item.value) {
      return
    }
    item.value = await leavesApi.cancelLeave(item.value.id, { version: item.value.version })
  },
)

function openReview(mode: 'approve' | 'reject'): void {
  reviewMode.value = mode
  reviewComment.value = ''
  reviewAction.reset()
  reviewDialogVisible.value = true
}

const reviewAction = useFormAction(async () => {
  if (!item.value) {
    return
  }
  const comment = reviewComment.value.trim()
  if (reviewMode.value === 'approve') {
    item.value = await leavesApi.approveLeave(item.value.id, {
      version: item.value.version,
      reviewComment: comment || undefined,
    })
    ElMessage.success('已核准請假單')
  } else {
    item.value = await leavesApi.rejectLeave(item.value.id, {
      version: item.value.version,
      reviewComment: comment,
    })
    ElMessage.success('已退回請假單')
  }
  reviewDialogVisible.value = false
})

watch(leaveId, () => {
  void loadDetail()
})

onMounted(async () => {
  await metadataStore.fetchParamGroups(['leave_type', 'leave_status'])
  await loadDetail()
})
</script>

<template>
  <PageContainer
    :title="item ? `請假單明細：${item.requestNo}` : '請假單明細'"
    description="檢視完整請假資訊、事由與主管簽核結果"
  >
    <template #actions>
      <el-button :icon="ArrowLeft" @click="goBack">返回列表</el-button>
      <template v-if="item && item.status === 'PENDING'">
        <template v-if="canApprove && isFromApprovals">
          <el-button type="success" @click="openReview('approve')">核准</el-button>
          <el-button type="danger" @click="openReview('reject')">退回</el-button>
        </template>
        <el-button
          v-else-if="canCancel && !isFromApprovals"
          type="danger"
          plain
          :loading="cancelAction.loading.value"
          @click="cancelAction.execute()"
        >
          撤回請假單
        </el-button>
      </template>
    </template>

    <el-alert v-if="loadError" type="error" :closable="false" :title="loadError" class="mb-4" />

    <div v-loading="loading" class="space-y-6">
      <el-card v-if="item" shadow="never">
        <template #header>
          <div class="flex flex-wrap items-center justify-between gap-2">
            <span class="font-medium">基本資訊</span>
            <StatusTag :status="item.status" group="leave_status" />
          </div>
        </template>

        <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
          <div>
            <div class="sh-muted-text mb-1 text-xs">請假單號</div>
            <div class="sh-mono-code font-medium">{{ item.requestNo }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">假別</div>
            <div>{{ getLeaveTypeLabel(item.leaveType) }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">申請人</div>
            <div>{{ item.employeeName }}（{{ item.employeeNo }}）</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">部門快照</div>
            <div>{{ item.departmentName }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">請假區間</div>
            <div>{{ formatLeaveRange(item) }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">總天數</div>
            <div class="font-medium">{{ item.totalDays }} 天</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">送出時間</div>
            <div>{{ formatDateTime(item.createdAt) }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">最後更新時間</div>
            <div>{{ formatDateTime(item.updatedAt) }}</div>
          </div>
        </div>

        <el-divider />

        <div>
          <div class="sh-muted-text mb-2 text-xs">請假事由</div>
          <div class="whitespace-pre-wrap rounded border border-[var(--el-border-color-lighter)] p-4">
            {{ item.reason }}
          </div>
        </div>
      </el-card>

      <el-card v-if="item" shadow="never">
        <template #header>
          <span class="font-medium">簽核紀錄</span>
        </template>

        <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
          <div>
            <div class="sh-muted-text mb-1 text-xs">簽核主管</div>
            <div>{{ item.reviewerName || '尚未簽核' }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">簽核時間</div>
            <div>{{ item.reviewedAt ? formatDateTime(item.reviewedAt) : '—' }}</div>
          </div>
        </div>

        <div class="mt-4">
          <div class="sh-muted-text mb-2 text-xs">簽核意見</div>
          <div class="whitespace-pre-wrap rounded border border-[var(--el-border-color-lighter)] p-4">
            {{ item.reviewComment || '—' }}
          </div>
        </div>
      </el-card>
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
  </PageContainer>
</template>
