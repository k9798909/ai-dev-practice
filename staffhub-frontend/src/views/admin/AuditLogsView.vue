<script setup lang="ts">
import { Refresh, Search, View } from '@element-plus/icons-vue'
import { onMounted, ref } from 'vue'

import {
  auditLogsApi,
  type AuditLogDetail,
  type AuditLogListItem,
} from '@/api/auditLogs'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { formatDateTime } from '@/utils/date'

const MODULE_OPTIONS = [
  { label: '認證安全 (AUTH)', value: 'AUTH' },
  { label: '帳號管理 (ADMIN_USER)', value: 'ADMIN_USER' },
  { label: '角色權限 (ADMIN_ROLE)', value: 'ADMIN_ROLE' },
  { label: '組織架構 (DEPARTMENT)', value: 'DEPARTMENT' },
  { label: '員工主檔 (EMPLOYEE)', value: 'EMPLOYEE' },
  { label: '系統參數 (SYS_PARAM)', value: 'SYS_PARAM' },
  { label: '選單管理 (MENU)', value: 'MENU' },
]

const ACTION_OPTIONS = [
  { label: '新增 (CREATE)', value: 'CREATE' },
  { label: '編輯 (UPDATE)', value: 'UPDATE' },
  { label: '狀態變更 (STATUS_CHANGE)', value: 'STATUS_CHANGE' },
  { label: '指派角色 (UPDATE_ROLES)', value: 'UPDATE_ROLES' },
  { label: '更新權限 (UPDATE_PERMISSIONS)', value: 'UPDATE_PERMISSIONS' },
  { label: '重設密碼 (RESET_PASSWORD)', value: 'RESET_PASSWORD' },
  { label: '本人改密 (CHANGE_PASSWORD)', value: 'CHANGE_PASSWORD' },
  { label: '登入鎖定 (LOGIN_LOCKED)', value: 'LOGIN_LOCKED' },
  { label: '解除鎖定 (UNLOCK)', value: 'UNLOCK' },
  { label: '指派主管 (ASSIGN_MANAGER)', value: 'ASSIGN_MANAGER' },
  { label: '解除主管 (REMOVE_MANAGER)', value: 'REMOVE_MANAGER' },
  { label: '刪除 (DELETE)', value: 'DELETE' },
]

const FIELD_NAME_OPTIONS = [
  { label: '狀態 (status)', value: 'status' },
  { label: '持有角色 (roles)', value: 'roles' },
  { label: '功能權限碼 (permissions)', value: 'permissions' },
  { label: '名稱 (name)', value: 'name' },
  { label: '組織代碼 (code)', value: 'code' },
  { label: '上層節點 ID (parentId)', value: 'parentId' },
  { label: '組織單位 ID (departmentId)', value: 'departmentId' },
  { label: '姓名 (fullName)', value: 'fullName' },
  { label: '職稱 (jobTitle)', value: 'jobTitle' },
  { label: '在職狀態 (employmentStatus)', value: 'employmentStatus' },
  { label: '電子信箱 (email)', value: 'email' },
  { label: '聯絡電話 (phone)', value: 'phone' },
  { label: '參數顯示名稱 (paramLabel)', value: 'paramLabel' },
  { label: '顯示名稱 (title)', value: 'title' },
  { label: '路由路徑 (path)', value: 'path' },
  { label: '是否啟用 (enabled)', value: 'enabled' },
  { label: '側邊欄顯示 (visible)', value: 'visible' },
  { label: '必須修改密碼 (mustChangePassword)', value: 'mustChangePassword' },
  { label: '鎖定截止時間 (lockedUntil)', value: 'lockedUntil' },
]

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    module: undefined as string | undefined,
    action: undefined as string | undefined,
    actorUsername: '' as string | undefined,
    targetId: '' as string | undefined,
    fieldName: undefined as string | undefined,
    traceId: '' as string | undefined,
    from: undefined as string | undefined,
    to: undefined as string | undefined,
  },
})

const dateRange = ref<[string, string] | null>(
  filters.from && filters.to ? [filters.from, filters.to] : null,
)

const total = ref(0)
const rows = ref<AuditLogListItem[]>([])

const drawerVisible = ref(false)
const detail = ref<AuditLogDetail | null>(null)
const detailLoading = ref(false)

const { loading, execute: loadLogs } = useAsyncAction(async () => {
  filters.from = dateRange.value?.[0] || undefined
  filters.to = dateRange.value?.[1] || undefined
  const res = await auditLogsApi.listAuditLogs({
    module: filters.module || undefined,
    action: filters.action || undefined,
    actorUsername: filters.actorUsername?.trim() || undefined,
    targetId: filters.targetId?.trim() || undefined,
    fieldName: filters.fieldName?.trim() || undefined,
    traceId: filters.traceId?.trim() || undefined,
    from: filters.from,
    to: filters.to,
    page: page.value,
    size: size.value,
  })
  rows.value = res.items ?? []
  total.value = res.total ?? 0
})

function handleSearch(): void {
  filters.from = dateRange.value?.[0] || undefined
  filters.to = dateRange.value?.[1] || undefined
  page.value = 1
  void syncToUrl()
  void loadLogs()
}

function handleReset(): void {
  dateRange.value = null
  void resetFilters()
  void loadLogs()
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage
  void syncToUrl()
  void loadLogs()
}

function handleSizeChange(nextSize: number): void {
  size.value = nextSize
  page.value = 1
  void syncToUrl()
  void loadLogs()
}

async function openDetail(row: AuditLogListItem): Promise<void> {
  if (row.id === undefined) return
  drawerVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await auditLogsApi.getAuditLogById(row.id)
  } finally {
    detailLoading.value = false
  }
}

function formatSnapshotValue(value: unknown): string {
  if (value === null || value === undefined || value === '') {
    return '-'
  }
  if (value === true || value === 'true') {
    return '是'
  }
  if (value === false || value === 'false') {
    return '否'
  }
  if (typeof value === 'object') {
    return JSON.stringify(value)
  }
  return String(value)
}

function formatJson(value: unknown): string {
  if (value === null || value === undefined) {
    return 'null'
  }
  return JSON.stringify(value, null, 2)
}

function actionTagType(action: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  if (action === 'CREATE' || action === 'ASSIGN_MANAGER') return 'success'
  if (action === 'DELETE' || action === 'REMOVE_MANAGER') return 'danger'
  if (action === 'RESET_PASSWORD' || action === 'STATUS_CHANGE') return 'warning'
  return 'primary'
}

onMounted(() => {
  void loadLogs()
})
</script>

<template>
  <PageContainer
    title="操作稽核日誌"
    description="唯讀查詢後台關鍵異動紀錄與脫敏後的變更前後快照（Append-only，可透過 Trace ID 串聯前／後端日誌）"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadLogs">重新整理</el-button>
    </template>

    <el-card shadow="never" class="sh-surface-card mb-4">
      <el-form :inline="true" :model="filters" class="flex flex-wrap items-center gap-y-2" @submit.prevent="handleSearch">
        <el-form-item label="模組">
          <el-select
            v-model="filters.module"
            placeholder="全部模組"
            clearable
            style="width: 190px"
            data-testid="filter-module"
          >
            <el-option v-for="opt in MODULE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>

        <el-form-item label="動作">
          <el-select
            v-model="filters.action"
            placeholder="全部動作"
            clearable
            style="width: 210px"
            data-testid="filter-action"
          >
            <el-option v-for="opt in ACTION_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>

        <el-form-item label="操作者">
          <el-input
            v-model="filters.actorUsername"
            placeholder="帳號關鍵字"
            clearable
            style="width: 150px"
            data-testid="filter-actor"
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="目標 ID">
          <el-input
            v-model="filters.targetId"
            placeholder="目標識別碼"
            clearable
            style="width: 130px"
            data-testid="filter-target-id"
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="異動欄位">
          <el-select
            v-model="filters.fieldName"
            placeholder="全部欄位"
            clearable
            filterable
            allow-create
            default-first-option
            style="width: 210px"
            data-testid="filter-field-name"
          >
            <el-option v-for="opt in FIELD_NAME_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>

        <el-form-item label="Trace ID">
          <el-input
            v-model="filters.traceId"
            placeholder="完整追蹤碼"
            clearable
            style="width: 220px"
            data-testid="filter-trace-id"
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="時間區間">
          <el-date-picker
            v-model="dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="開始時間"
            end-placeholder="結束時間"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 340px"
          />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :icon="Search" data-testid="search-btn" @click="handleSearch">查詢</el-button>
          <el-button data-testid="reset-btn" @click="handleReset">重設</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="sh-surface-card">
      <el-table v-loading="loading" :data="rows" stripe empty-text="查無符合條件的稽核日誌">
        <el-table-column label="時間" width="165">
          <template #default="{ row }">
            <span class="sh-muted-text text-sm">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="actorUsername" label="操作者" width="130" />

        <el-table-column prop="module" label="模組" width="140">
          <template #default="{ row }">
            <div class="leading-tight">
              <div class="text-sm font-medium">{{ row.moduleLabel || row.module }}</div>
              <div class="sh-mono-code sh-muted-text text-[11px]">{{ row.module }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="動作" width="130">
          <template #default="{ row }">
            <el-tag size="small" :type="actionTagType(row.action)">{{ row.actionLabel || row.action }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="目標對象" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.targetLabel || row.targetId }}</span>
            <span class="sh-muted-text ml-1 text-xs">({{ row.targetType }} #{{ row.targetId }})</span>
          </template>
        </el-table-column>

        <el-table-column prop="ipAddress" label="來源 IP" width="130">
          <template #default="{ row }">
            <span class="sh-mono-code text-xs">{{ row.ipAddress || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="traceId" label="Trace ID" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="sh-mono-code text-xs">{{ row.traceId }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="90" fixed="right" align="center">
          <template #default="{ row }">
            <el-button
              size="small"
              type="primary"
              link
              :icon="View"
              :data-testid="`view-audit-${row.id}`"
              @click="openDetail(row)"
            >
              詳情
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="mt-4 flex justify-end">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <el-drawer v-model="drawerVisible" title="稽核日誌詳情" size="640px" destroy-on-close>
      <div v-loading="detailLoading" class="min-h-40 space-y-4">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="紀錄 ID">{{ detail.id }}</el-descriptions-item>
            <el-descriptions-item label="時間">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
            <el-descriptions-item label="操作者">{{ detail.actorUsername }}</el-descriptions-item>
            <el-descriptions-item label="來源 IP">{{ detail.ipAddress || '-' }}</el-descriptions-item>
            <el-descriptions-item label="模組">
              <span>{{ detail.moduleLabel || detail.module }}</span>
              <span class="sh-mono-code sh-muted-text ml-1 text-xs">({{ detail.module }})</span>
            </el-descriptions-item>
            <el-descriptions-item label="動作">
              <span>{{ detail.actionLabel || detail.action }}</span>
              <span class="sh-mono-code sh-muted-text ml-1 text-xs">({{ detail.action }})</span>
            </el-descriptions-item>
            <el-descriptions-item label="目標" :span="2">
              {{ detail.targetLabel || detail.targetId }}（{{ detail.targetType }} #{{ detail.targetId }}）
            </el-descriptions-item>
            <el-descriptions-item label="Trace ID" :span="2">
              <span class="sh-mono-code text-xs">{{ detail.traceId }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <div>
            <h4 class="mb-2 text-sm font-semibold">欄位變更差異（Changed Fields）</h4>
            <el-table :data="detail.changedFields" size="small" border empty-text="無欄位差異">
              <el-table-column label="欄位" width="190">
                <template #default="{ row }">
                  <div class="leading-tight">
                    <div class="text-xs font-medium">{{ row.label || row.field }}</div>
                    <div v-if="row.label && row.label !== row.field" class="sh-mono-code sh-muted-text text-[11px]">
                      {{ row.field }}
                    </div>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="變更前">
                <template #default="{ row }">
                  <span class="break-all text-xs text-slate-500">{{ formatSnapshotValue(row.before) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="變更後">
                <template #default="{ row }">
                  <span class="break-all text-xs font-medium text-emerald-700 dark:text-emerald-400">
                    {{ formatSnapshotValue(row.after) }}
                  </span>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <div class="grid grid-cols-1 gap-3 md:grid-cols-2">
            <div>
              <h4 class="mb-1 text-sm font-semibold">變更前快照（beforeData）</h4>
              <pre class="bg-black/5 overflow-auto rounded p-2 text-xs dark:bg-white/5">{{ formatJson(detail.beforeData) }}</pre>
            </div>
            <div>
              <h4 class="mb-1 text-sm font-semibold">變更後快照（afterData）</h4>
              <pre class="bg-black/5 overflow-auto rounded p-2 text-xs dark:bg-white/5">{{ formatJson(detail.afterData) }}</pre>
            </div>
          </div>
        </template>
      </div>
    </el-drawer>
  </PageContainer>
</template>
