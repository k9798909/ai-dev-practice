<script setup lang="ts">
import { Delete, Edit, Lock, Plus, Refresh } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { onMounted, ref } from 'vue'

import { menusApi, type AdminMenuTreeNode } from '@/api/menus'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { resolveMenuIcon } from '@/constants/menuIcons'
import { useMenuStore } from '@/stores/menu'
import { useMetadataStore } from '@/stores/metadata'
import MenuFormDialog from './MenuFormDialog.vue'

const menuStore = useMenuStore()
const metadataStore = useMetadataStore()

const tree = ref<AdminMenuTreeNode[]>([])
const dialogVisible = ref(false)
const editingNode = ref<AdminMenuTreeNode | null>(null)
const defaultParentId = ref<number | null>(null)
const busyId = ref<number | null>(null)

const { loading, execute: loadTree } = useAsyncAction(async () => {
  tree.value = await menusApi.fetchAdminMenus()
})

async function refreshAll(): Promise<void> {
  await Promise.all([loadTree(), menuStore.fetchMenus(true)])
}

function openCreateDialog(parentId: number | null = null): void {
  editingNode.value = null
  defaultParentId.value = parentId
  dialogVisible.value = true
}

function openEditDialog(row: AdminMenuTreeNode): void {
  editingNode.value = row
  defaultParentId.value = row.parentId
  dialogVisible.value = true
}

async function handleSaved(): Promise<void> {
  ElMessage.success(editingNode.value ? '已更新選單節點' : '已新增選單節點')
  await refreshAll()
}

async function handleToggle(row: AdminMenuTreeNode, field: 'enabled' | 'visible'): Promise<void> {
  const nextValue = !row[field]
  const actionLabel =
    field === 'enabled' ? (nextValue ? '啟用' : '停用') : nextValue ? '顯示' : '隱藏'

  busyId.value = row.id
  try {
    await menusApi.updateMenuStatus(row.id, {
      [field]: nextValue,
      version: row.version,
    })
    ElMessage.success(`已${actionLabel}選單「${row.title}」`)
    await refreshAll()
  } catch {
    // 錯誤已由 Axios 全域攔截器提示；此處重抓最新 version
    await loadTree()
  } finally {
    busyId.value = null
  }
}

async function handleDelete(row: AdminMenuTreeNode): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `確定要刪除選單「${row.title}（${row.code}）」嗎？此操作無法復原。`,
      '刪除確認',
      { type: 'warning', confirmButtonText: '確定刪除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }

  busyId.value = row.id
  try {
    await menusApi.deleteMenu(row.id)
    ElMessage.success('已刪除選單節點')
    await refreshAll()
  } catch {
    await loadTree()
  } finally {
    busyId.value = null
  }
}

onMounted(() => {
  void Promise.all([loadTree(), metadataStore.fetchAuthMetadata()])
})
</script>

<template>
  <PageContainer
    title="動態選單管理"
    description="維護側邊欄樹狀結構與權限碼綁定；儲存後側邊欄立即同步，空目錄將自動隱藏"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadTree">重新整理</el-button>
      <el-button
        type="primary"
        :icon="Plus"
        data-testid="create-menu-btn"
        @click="openCreateDialog(null)"
      >
        新增選單節點
      </el-button>
    </template>

    <el-card shadow="never" class="sh-surface-card">
      <el-table
        v-loading="loading"
        :data="tree"
        row-key="id"
        default-expand-all
        :tree-props="{ children: 'children' }"
        empty-text="目前尚無任何選單節點"
      >
        <el-table-column label="顯示名稱" min-width="220">
          <template #default="{ row }">
            <span class="inline-flex items-center gap-2 font-medium">
              <el-icon :size="16">
                <component :is="resolveMenuIcon(row.iconKey, row.menuType === 'DIR')" />
              </el-icon>
              <span>{{ row.title }}</span>
              <el-tag
                v-if="row.isSystem"
                size="small"
                type="warning"
                effect="light"
                data-testid="menu-system-badge"
              >
                <span class="inline-flex items-center gap-1">
                  <el-icon><Lock /></el-icon>
                  系統核心
                </span>
              </el-tag>
            </span>
          </template>
        </el-table-column>

        <el-table-column prop="code" label="選單代碼" min-width="140">
          <template #default="{ row }">
            <span class="sh-mono-code">{{ row.code }}</span>
          </template>
        </el-table-column>

        <el-table-column label="類型" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.menuType === 'DIR' ? 'warning' : 'primary'" effect="plain">
              {{ row.menuType === 'DIR' ? '目錄' : '頁面' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column prop="path" label="站內路徑" min-width="150">
          <template #default="{ row }">
            <span class="sh-mono-code">{{ row.path || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="所需權限碼" min-width="180">
          <template #default="{ row }">
            <span v-if="!row.requiredAnyPermissions" class="sh-muted-text text-xs">全員可見</span>
            <span v-else class="sh-mono-code">{{ row.requiredAnyPermissions }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="sortOrder" label="排序" width="70" align="center" />

        <el-table-column label="顯示" width="80" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.visible"
              size="small"
              :loading="busyId === row.id"
              :disabled="row.code === 'admin-menus'"
              :data-testid="`toggle-visible-${row.code}`"
              @change="handleToggle(row, 'visible')"
            />
          </template>
        </el-table-column>

        <el-table-column label="啟用" width="80" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              size="small"
              :loading="busyId === row.id"
              :disabled="row.code === 'admin-menus'"
              :data-testid="`toggle-enabled-${row.code}`"
              @change="handleToggle(row, 'enabled')"
            />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <div class="flex items-center gap-1">
              <el-button
                v-if="row.menuType === 'DIR'"
                size="small"
                type="success"
                link
                :icon="Plus"
                :data-testid="`add-child-${row.code}`"
                @click="openCreateDialog(row.id)"
              >
                子節點
              </el-button>
              <el-button
                size="small"
                type="primary"
                link
                :icon="Edit"
                :data-testid="`edit-menu-${row.code}`"
                @click="openEditDialog(row)"
              >
                編輯
              </el-button>
              <el-button
                v-if="!row.isSystem"
                size="small"
                type="danger"
                link
                :icon="Delete"
                :loading="busyId === row.id"
                :data-testid="`delete-menu-${row.code}`"
                @click="handleDelete(row)"
              >
                刪除
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <MenuFormDialog
      v-model:visible="dialogVisible"
      :editing-node="editingNode"
      :default-parent-id="defaultParentId"
      :all-nodes="tree"
      @saved="handleSaved"
    />
  </PageContainer>
</template>
