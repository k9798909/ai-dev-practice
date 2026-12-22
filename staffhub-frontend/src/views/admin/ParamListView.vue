<script setup lang="ts">
import { Delete, Edit, Lock, Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { onMounted, ref } from 'vue'

import { paramsApi, type SysParamItem } from '@/api/params'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'
import ParamFormDialog from './ParamFormDialog.vue'

const metadataStore = useMetadataStore()

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    groupCode: undefined as string | undefined,
    keyword: '' as string | undefined,
    enabled: undefined as string | undefined,
  },
})

const total = ref(0)
const rows = ref<SysParamItem[]>([])
const groups = ref<string[]>([])

const dialogVisible = ref(false)
const editingItem = ref<SysParamItem | null>(null)
const busyId = ref<number | null>(null)

const { loading, execute: loadParams } = useAsyncAction(async () => {
  const enabledBool =
    filters.enabled === 'true' ? true : filters.enabled === 'false' ? false : undefined
  const res = await paramsApi.listAdminParams({
    groupCode: filters.groupCode || undefined,
    keyword: filters.keyword?.trim() || undefined,
    enabled: enabledBool,
    page: page.value,
    size: size.value,
  })
  rows.value = res.items
  total.value = res.total
})

async function loadGroups(): Promise<void> {
  try {
    groups.value = await paramsApi.listGroups()
  } catch {
    groups.value = []
  }
}

function handleSearch(): void {
  page.value = 1
  void syncToUrl()
  void loadParams()
}

function handleReset(): void {
  void resetFilters()
  void loadParams()
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage
  void syncToUrl()
  void loadParams()
}

function handleSizeChange(nextSize: number): void {
  size.value = nextSize
  page.value = 1
  void syncToUrl()
  void loadParams()
}

function openCreateDialog(): void {
  editingItem.value = null
  dialogVisible.value = true
}

function openEditDialog(row: SysParamItem): void {
  editingItem.value = row
  dialogVisible.value = true
}

async function handleSaved(groupCode: string): Promise<void> {
  ElMessage.success(editingItem.value ? '已更新系統參數' : '已新增系統參數')
  await Promise.all([loadParams(), loadGroups(), metadataStore.fetchParamGroups([groupCode], true)])
}

async function handleToggleStatus(row: SysParamItem): Promise<void> {
  const targetEnabled = !row.enabled
  const actionLabel = targetEnabled ? '啟用' : '停用'
  try {
    await ElMessageBox.confirm(
      `確定要${actionLabel}參數「${row.groupCode} / ${row.paramKey}（${row.paramLabel}）」嗎？`,
      `${actionLabel}確認`,
      { type: 'warning', confirmButtonText: `確定${actionLabel}`, cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  busyId.value = row.id
  try {
    await paramsApi.updateStatus(row.id, { enabled: targetEnabled, version: row.version })
    ElMessage.success(`已${actionLabel}參數`)
    await Promise.all([loadParams(), metadataStore.fetchParamGroups([row.groupCode], true)])
  } catch {
    // 錯誤已由 Axios 全域攔截器提示；此處捕獲避免 Unhandled Rejection 並同步最新 version
    await loadParams()
  } finally {
    busyId.value = null
  }
}

async function handleDelete(row: SysParamItem): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `確定要刪除參數「${row.groupCode} / ${row.paramKey}（${row.paramLabel}）」嗎？此操作無法復原。`,
      '刪除確認',
      { type: 'warning', confirmButtonText: '確定刪除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  busyId.value = row.id
  try {
    await paramsApi.deleteParam(row.id)
    ElMessage.success('已刪除參數')
    await Promise.all([loadParams(), loadGroups(), metadataStore.fetchParamGroups([row.groupCode], true)])
  } catch {
    // 錯誤已由 Axios 全域攔截器提示；此處捕獲避免 Unhandled Rejection 並重新同步清單
    await loadParams()
  } finally {
    busyId.value = null
  }
}

onMounted(() => {
  void Promise.all([loadParams(), loadGroups()])
})
</script>

<template>
  <PageContainer
    title="系統參數維護"
    description="維護通用系統字典與下拉選項；標記為系統核心的參數受保護不可停用、改鍵或刪除"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadParams">重新整理</el-button>
      <el-button type="primary" :icon="Plus" data-testid="create-param-btn" @click="openCreateDialog">
        新增參數
      </el-button>
    </template>

    <el-card shadow="never" class="sh-surface-card mb-4">
      <el-form :inline="true" :model="filters" class="flex flex-wrap items-center gap-y-2" @submit.prevent="handleSearch">
        <el-form-item label="群組">
          <el-select
            v-model="filters.groupCode"
            placeholder="全部群組"
            clearable
            filterable
            style="width: 200px"
            data-testid="filter-group"
          >
            <el-option v-for="group in groups" :key="group" :label="group" :value="group" />
          </el-select>
        </el-form-item>

        <el-form-item label="關鍵字">
          <el-input
            v-model="filters.keyword"
            placeholder="搜尋鍵值、顯示名稱或說明"
            clearable
            style="width: 220px"
            data-testid="filter-keyword"
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="狀態">
          <el-select
            v-model="filters.enabled"
            placeholder="全部狀態"
            clearable
            style="width: 140px"
            data-testid="filter-status"
          >
            <el-option label="啟用中" value="true" />
            <el-option label="已停用" value="false" />
          </el-select>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :icon="Search" @click="handleSearch">查詢</el-button>
          <el-button @click="handleReset">重設</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="sh-surface-card">
      <el-table v-loading="loading" :data="rows" stripe empty-text="查無符合條件的系統參數">
        <el-table-column prop="groupCode" label="群組代碼" min-width="150">
          <template #default="{ row }">
            <span class="sh-mono-code">{{ row.groupCode }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="paramKey" label="參數鍵值" min-width="130">
          <template #default="{ row }">
            <span class="sh-mono-code">{{ row.paramKey }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="paramLabel" label="顯示名稱" min-width="140" />

        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />

        <el-table-column label="屬性" width="110" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isSystem" size="small" type="warning" effect="light" data-testid="system-badge">
              <span class="inline-flex items-center gap-1">
                <el-icon><Lock /></el-icon>
                系統核心
              </span>
            </el-tag>
            <el-tag v-else size="small" type="info" effect="plain">自訂</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="狀態" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
              {{ row.enabled ? '啟用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column prop="description" label="說明" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.description || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="最後更新" width="160">
          <template #default="{ row }">
            <span class="sh-muted-text text-sm">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <div class="flex items-center gap-1">
              <el-button
                size="small"
                type="primary"
                link
                :icon="Edit"
                :data-testid="`edit-param-${row.id}`"
                @click="openEditDialog(row)"
              >
                編輯
              </el-button>
              <template v-if="!row.isSystem">
                <el-button
                  size="small"
                  :type="row.enabled ? 'warning' : 'success'"
                  link
                  :loading="busyId === row.id"
                  :data-testid="`toggle-param-${row.id}`"
                  @click="handleToggleStatus(row)"
                >
                  {{ row.enabled ? '停用' : '啟用' }}
                </el-button>
                <el-button
                  size="small"
                  type="danger"
                  link
                  :icon="Delete"
                  :loading="busyId === row.id"
                  :data-testid="`delete-param-${row.id}`"
                  @click="handleDelete(row)"
                >
                  刪除
                </el-button>
              </template>
              <el-tooltip v-else content="系統核心參數不可停用或刪除" placement="top">
                <span class="sh-muted-text inline-flex items-center gap-1 pl-1 text-xs">
                  <el-icon><Lock /></el-icon>
                  已鎖定
                </span>
              </el-tooltip>
            </div>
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

    <ParamFormDialog
      v-model:visible="dialogVisible"
      :editing-item="editingItem"
      :existing-groups="groups"
      @saved="handleSaved"
    />
  </PageContainer>
</template>
