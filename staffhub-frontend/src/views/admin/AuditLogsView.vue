<script setup lang="ts">
import { Refresh, View } from '@element-plus/icons-vue'
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { auditLogsApi, type AuditLogListItem } from '@/api/auditLogs'
import DataTableCard from '@/components/common/DataTableCard.vue'
import FilterBar from '@/components/common/FilterBar.vue'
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
  { label: '請假管理 (LEAVE)', value: 'LEAVE' },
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
  { label: '核准 (APPROVE)', value: 'APPROVE' },
  { label: '退回 (REJECT)', value: 'REJECT' },
  { label: '撤回 (CANCEL)', value: 'CANCEL' },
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

const route = useRoute()
const router = useRouter()

const total = ref(0)
const rows = ref<AuditLogListItem[]>([])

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

function openDetail(row: AuditLogListItem): void {
  if (row.id === undefined) return
  void router.push({
    path: `/admin/audit-logs/${row.id}`,
    query: { returnTo: route.fullPath },
  })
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

    <FilterBar
      :loading="loading"
      search-test-id="search-btn"
      reset-test-id="reset-btn"
      @search="handleSearch"
      @reset="handleReset"
    >
      <el-select
        v-model="filters.module"
        placeholder="全部模組"
        clearable
        style="width: 190px"
        data-testid="filter-module"
      >
        <el-option v-for="opt in MODULE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>

      <el-select
        v-model="filters.action"
        placeholder="全部動作"
        clearable
        style="width: 210px"
        data-testid="filter-action"
      >
        <el-option v-for="opt in ACTION_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>

      <el-input
        v-model="filters.actorUsername"
        placeholder="操作者帳號"
        clearable
        style="width: 150px"
        data-testid="filter-actor"
        @keyup.enter="handleSearch"
      />

      <el-input
        v-model="filters.targetId"
        placeholder="目標 ID"
        clearable
        style="width: 130px"
        data-testid="filter-target-id"
        @keyup.enter="handleSearch"
      />

      <el-select
        v-model="filters.fieldName"
        placeholder="異動欄位"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 210px"
        data-testid="filter-field-name"
      >
        <el-option v-for="opt in FIELD_NAME_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>

      <el-input
        v-model="filters.traceId"
        placeholder="Trace ID（完整追蹤碼）"
        clearable
        style="width: 220px"
        data-testid="filter-trace-id"
        @keyup.enter="handleSearch"
      />

      <el-date-picker
        v-model="dateRange"
        type="datetimerange"
        range-separator="至"
        start-placeholder="開始時間"
        end-placeholder="結束時間"
        value-format="YYYY-MM-DDTHH:mm:ss"
        style="width: 340px"
      />
    </FilterBar>

    <DataTableCard
      v-model:page="page"
      v-model:size="size"
      :total="total"
      @page-change="handlePageChange"
      @size-change="handleSizeChange"
    >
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
    </DataTableCard>
  </PageContainer>
</template>
