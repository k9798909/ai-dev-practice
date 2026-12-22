<script setup lang="ts">
import { ArrowLeft } from '@element-plus/icons-vue'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { auditLogsApi, type AuditLogDetail } from '@/api/auditLogs'
import PageContainer from '@/components/common/PageContainer.vue'
import { sanitizeRedirectPath } from '@/router/redirect'
import { formatDateTime } from '@/utils/date'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const detail = ref<AuditLogDetail | null>(null)
const loadError = ref('')

const logId = computed(() => Number(route.params.id))
const returnPath = computed(() => {
  const raw = typeof route.query.returnTo === 'string' ? route.query.returnTo : ''
  return sanitizeRedirectPath(raw || '/admin/audit-logs')
})

function formatJson(value: unknown): string {
  if (value === null || value === undefined) {
    return '（無）'
  }
  return JSON.stringify(value, null, 2)
}

function goBack(): void {
  void router.push(returnPath.value)
}

async function loadDetail(): Promise<void> {
  if (!Number.isInteger(logId.value) || logId.value <= 0) {
    loadError.value = '無效的稽核日誌 ID'
    detail.value = null
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    detail.value = await auditLogsApi.getAuditLogById(logId.value)
  } catch {
    detail.value = null
    loadError.value = '查無此稽核日誌紀錄，或您無權限檢視。'
  } finally {
    loading.value = false
  }
}

watch(logId, () => {
  void loadDetail()
})

onMounted(() => {
  void loadDetail()
})
</script>

<template>
  <PageContainer
    :title="detail ? `稽核日誌詳情 #${detail.id}` : '稽核日誌詳情'"
    description="檢視完整操作脈絡、欄位變更明細與變更前後脫敏快照"
  >
    <template #actions>
      <el-button :icon="ArrowLeft" @click="goBack">返回稽核日誌</el-button>
    </template>

    <el-alert v-if="loadError" type="error" :closable="false" :title="loadError" class="mb-4" />

    <div v-loading="loading" class="space-y-6">
      <el-card v-if="detail" shadow="never" class="sh-surface-card">
        <template #header>
          <span class="font-medium">操作基本資訊</span>
        </template>
        <div class="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-4">
          <div>
            <div class="sh-muted-text mb-1 text-xs">紀錄 ID</div>
            <div class="sh-mono-code font-medium">#{{ detail.id }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">操作時間</div>
            <div>{{ formatDateTime(detail.createdAt) }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">操作者</div>
            <div>{{ detail.actorUsername }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">來源 IP</div>
            <div class="sh-mono-code">{{ detail.ipAddress || '-' }}</div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">模組</div>
            <div>
              <span>{{ detail.moduleLabel || detail.module }}</span>
              <span class="sh-mono-code sh-muted-text ml-1 text-xs">({{ detail.module }})</span>
            </div>
          </div>
          <div>
            <div class="sh-muted-text mb-1 text-xs">動作</div>
            <div>
              <span>{{ detail.actionLabel || detail.action }}</span>
              <span class="sh-mono-code sh-muted-text ml-1 text-xs">({{ detail.action }})</span>
            </div>
          </div>
          <div class="md:col-span-2">
            <div class="sh-muted-text mb-1 text-xs">目標對象</div>
            <div>
              {{ detail.targetLabel || detail.targetId }}（{{ detail.targetType }} #{{
                detail.targetId
              }}）
            </div>
          </div>
          <div class="md:col-span-2 lg:col-span-4">
            <div class="sh-muted-text mb-1 text-xs">Trace ID</div>
            <div class="sh-mono-code break-all text-sm">{{ detail.traceId }}</div>
          </div>
        </div>
      </el-card>

      <el-card v-if="detail" shadow="never" class="sh-surface-card">
        <template #header>
          <span class="font-medium">欄位變更明細</span>
        </template>
        <el-table :data="detail.changedFields" border stripe empty-text="無欄位差異">
          <el-table-column label="欄位" min-width="200">
            <template #default="{ row }">
              <div class="font-medium">{{ row.label || row.field }}</div>
              <div
                v-if="row.label && row.label !== row.field"
                class="sh-mono-code sh-muted-text text-xs"
              >
                {{ row.field }}
              </div>
            </template>
          </el-table-column>
          <el-table-column label="變更前" min-width="240">
            <template #default="{ row }">
              <span class="sh-mono-code break-all">{{ row.before ?? '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="變更後" min-width="240">
            <template #default="{ row }">
              <span class="sh-mono-code break-all">{{ row.after ?? '-' }}</span>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card v-if="detail" shadow="never" class="sh-surface-card">
        <template #header>
          <span class="font-medium">原始快照（脫敏後 JSON）</span>
        </template>
        <div class="grid grid-cols-1 gap-4 lg:grid-cols-2">
          <div>
            <div class="sh-muted-text mb-2 text-xs font-medium">變更前 JSON</div>
            <pre class="bg-black/5 max-h-[520px] overflow-auto rounded p-4 text-xs dark:bg-white/5">{{ formatJson(detail.beforeData) }}</pre>
          </div>
          <div>
            <div class="sh-muted-text mb-2 text-xs font-medium">變更後 JSON</div>
            <pre class="bg-black/5 max-h-[520px] overflow-auto rounded p-4 text-xs dark:bg-white/5">{{ formatJson(detail.afterData) }}</pre>
          </div>
        </div>
      </el-card>
    </div>
  </PageContainer>
</template>
