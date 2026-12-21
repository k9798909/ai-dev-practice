<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'

import { menusApi, type AdminMenuTreeNode, type MenuType } from '@/api/menus'
import { useFormAction } from '@/composables/useFormAction'
import { MENU_ICON_OPTIONS, resolveMenuIcon } from '@/constants/menuIcons'
import { useMetadataStore } from '@/stores/metadata'

const props = defineProps<{
  visible: boolean
  editingNode: AdminMenuTreeNode | null
  defaultParentId: number | null
  allNodes: AdminMenuTreeNode[]
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  saved: []
}>()

const metadataStore = useMetadataStore()
const formRef = ref<FormInstance>()

const form = reactive({
  parentId: null as number | null,
  code: '',
  title: '',
  menuType: 'MENU' as MenuType,
  path: '',
  iconKey: 'Document' as string | null,
  permissionCodes: [] as string[],
  sortOrder: 0,
  visible: true,
  enabled: true,
})

const isEditMode = computed(() => props.editingNode !== null)
const isSystemProtected = computed(() => props.editingNode?.isSystem === true)
const isAdminMenusEntry = computed(() => props.editingNode?.code === 'admin-menus')
const dialogTitle = computed(() => (isEditMode.value ? '編輯選單節點' : '新增選單節點'))

function collectSubtreeIds(nodes: AdminMenuTreeNode[], targetId: number): Set<number> {
  const excluded = new Set<number>()
  function dfsCollect(node: AdminMenuTreeNode): void {
    excluded.add(node.id)
    for (const child of node.children) {
      dfsCollect(child)
    }
  }
  function findAndCollect(list: AdminMenuTreeNode[]): boolean {
    for (const item of list) {
      if (item.id === targetId) {
        dfsCollect(item)
        return true
      }
      if (findAndCollect(item.children)) {
        return true
      }
    }
    return false
  }
  findAndCollect(nodes)
  return excluded
}

const directoryOptions = computed<{ id: number; label: string }[]>(() => {
  const excluded = props.editingNode ? collectSubtreeIds(props.allNodes, props.editingNode.id) : new Set<number>()
  const result: { id: number; label: string }[] = []

  function walk(list: AdminMenuTreeNode[], depth: number): void {
    for (const node of list) {
      if (node.menuType === 'DIR' && !excluded.has(node.id)) {
        const prefix = depth > 0 ? `${'　'.repeat(depth)}└ ` : ''
        result.push({ id: node.id, label: `${prefix}${node.title} (${node.code})` })
      }
      if (node.children.length > 0) {
        walk(node.children, depth + 1)
      }
    }
  }
  walk(props.allNodes, 0)
  return result
})

const rules = computed<FormRules>(() => ({
  code: [
    { required: true, message: '請輸入選單代碼', trigger: 'blur' },
    {
      pattern: /^[a-z0-9][a-z0-9_-]{1,63}$/,
      message: '僅允許小寫英數字、底線與連字號（長度 2～64）',
      trigger: 'blur',
    },
  ],
  title: [
    { required: true, message: '請輸入顯示名稱', trigger: 'blur' },
    { max: 64, message: '長度不可超過 64 字元', trigger: 'blur' },
  ],
  menuType: [{ required: true, message: '請選擇節點類型', trigger: 'change' }],
  path:
    form.menuType === 'MENU'
      ? [
          { required: true, message: '頁面節點必須填寫路由路徑', trigger: 'blur' },
          {
            validator: (_rule, value: string, callback) => {
              const trimmed = (value ?? '').trim()
              if (!trimmed.startsWith('/') || trimmed.startsWith('//') || trimmed.includes('://') || trimmed.includes('..')) {
                callback(new Error('僅接受 / 開頭之安全站內路徑，不可包含外部網址或 ..'))
                return
              }
              callback()
            },
            trigger: 'blur',
          },
        ]
      : [],
}))

watch(
  () => form.menuType,
  (nextType) => {
    if (nextType === 'DIR') {
      form.path = ''
      formRef.value?.clearValidate('path')
    }
  },
)

watch(
  () => props.visible,
  (open) => {
    if (!open) {
      return
    }
    if (props.editingNode) {
      form.parentId = props.editingNode.parentId
      form.code = props.editingNode.code
      form.title = props.editingNode.title
      form.menuType = props.editingNode.menuType
      form.path = props.editingNode.path ?? ''
      form.iconKey = props.editingNode.iconKey
      form.permissionCodes = props.editingNode.requiredAnyPermissions
        ? props.editingNode.requiredAnyPermissions
            .split(',')
            .map((item) => item.trim())
            .filter(Boolean)
        : []
      form.sortOrder = props.editingNode.sortOrder
      form.visible = props.editingNode.visible
      form.enabled = props.editingNode.enabled
    } else {
      form.parentId = props.defaultParentId
      form.code = ''
      form.title = ''
      form.menuType = 'MENU'
      form.path = ''
      form.iconKey = 'Document'
      form.permissionCodes = []
      form.sortOrder = 10
      form.visible = true
      form.enabled = true
    }
    formRef.value?.clearValidate()
    reset()
  },
)

const {
  loading: submitting,
  errorMessage,
  fieldErrors,
  clearFieldError,
  reset,
  execute: handleSubmit,
} = useFormAction(async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }

  const payload = {
    parentId: form.parentId ?? null,
    code: form.code.trim(),
    title: form.title.trim(),
    menuType: form.menuType,
    path: form.menuType === 'DIR' ? null : form.path.trim(),
    iconKey: form.iconKey || null,
    requiredAnyPermissions:
      form.permissionCodes.length > 0 ? form.permissionCodes.join(',') : null,
    sortOrder: form.sortOrder,
    visible: form.visible,
    enabled: form.enabled,
  }

  if (props.editingNode) {
    await menusApi.updateMenu(props.editingNode.id, {
      ...payload,
      version: props.editingNode.version,
    })
  } else {
    await menusApi.createMenu(payload)
  }

  emit('saved')
  emit('update:visible', false)
})

function handleClose(): void {
  emit('update:visible', false)
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="dialogTitle"
    width="560px"
    destroy-on-close
    @update:model-value="handleClose"
  >
    <el-alert
      v-if="isAdminMenusEntry"
      type="warning"
      :closable="false"
      show-icon
      title="「選單管理」為系統防鎖死入口：不可修改代碼、停用、隱藏或刪除。"
      class="mb-4"
    />
    <el-alert
      v-else-if="isSystemProtected"
      type="info"
      :closable="false"
      show-icon
      title="系統核心選單受保護：不可修改選單代碼或刪除。"
      class="mb-4"
    />

    <el-alert
      v-if="errorMessage"
      type="error"
      :closable="false"
      show-icon
      :title="errorMessage"
      class="mb-4"
      data-testid="menu-form-error"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-width="110px"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="上層目錄" prop="parentId">
        <el-select
          v-model="form.parentId"
          placeholder="頂層（無上層目錄）"
          clearable
          class="w-full"
          data-testid="menu-parent-select"
        >
          <el-option
            v-for="opt in directoryOptions"
            :key="opt.id"
            :label="opt.label"
            :value="opt.id"
          />
        </el-select>
      </el-form-item>

      <el-form-item label="節點類型" prop="menuType">
        <el-radio-group v-model="form.menuType" data-testid="menu-type-group">
          <el-radio-button value="DIR">目錄群組 (DIR)</el-radio-button>
          <el-radio-button value="MENU">頁面連結 (MENU)</el-radio-button>
        </el-radio-group>
      </el-form-item>

      <el-form-item label="選單代碼" prop="code" :error="fieldErrors.code">
        <el-input
          v-model="form.code"
          :disabled="isSystemProtected"
          placeholder="例如：reports 或 hr-group"
          data-testid="menu-code-input"
          @input="clearFieldError('code')"
        />
      </el-form-item>

      <el-form-item label="顯示名稱" prop="title" :error="fieldErrors.title">
        <el-input
          v-model="form.title"
          placeholder="例如：員工報表"
          data-testid="menu-title-input"
          @input="clearFieldError('title')"
        />
      </el-form-item>

      <el-form-item label="站內路徑" prop="path" :error="fieldErrors.path">
        <el-input
          v-model="form.path"
          :disabled="form.menuType === 'DIR'"
          :placeholder="form.menuType === 'DIR' ? '目錄節點無路由路徑' : '例如：/admin/menus'"
          data-testid="menu-path-input"
          @input="clearFieldError('path')"
        />
      </el-form-item>

      <el-form-item label="圖示鍵名" prop="iconKey">
        <el-select
          v-model="form.iconKey"
          placeholder="選擇白名單圖示"
          clearable
          class="w-full"
          data-testid="menu-icon-select"
        >
          <el-option
            v-for="opt in MENU_ICON_OPTIONS"
            :key="opt.key"
            :label="opt.label"
            :value="opt.key"
          >
            <div class="flex items-center gap-2">
              <el-icon><component :is="resolveMenuIcon(opt.key)" /></el-icon>
              <span>{{ opt.label }}</span>
            </div>
          </el-option>
        </el-select>
      </el-form-item>

      <el-form-item label="所需權限碼" prop="requiredAnyPermissions">
        <el-select
          v-model="form.permissionCodes"
          multiple
          collapse-tags
          collapse-tags-tooltip
          placeholder="留空代表所有已登入者皆可見（任一命中即顯示）"
          class="w-full"
          data-testid="menu-perms-select"
        >
          <el-option
            v-for="perm in metadataStore.permissions"
            :key="perm.code"
            :label="`${perm.code}（${perm.name}）`"
            :value="perm.code"
          />
        </el-select>
      </el-form-item>

      <el-form-item label="排序值" prop="sortOrder">
        <el-input-number v-model="form.sortOrder" :min="0" :max="9999" data-testid="menu-sort-input" />
      </el-form-item>

      <div class="flex items-center gap-6">
        <el-form-item label="側邊欄顯示" prop="visible">
          <el-switch
            v-model="form.visible"
            :disabled="isAdminMenusEntry"
            data-testid="menu-visible-switch"
          />
        </el-form-item>
        <el-form-item label="啟用狀態" prop="enabled">
          <el-switch
            v-model="form.enabled"
            :disabled="isAdminMenusEntry"
            data-testid="menu-enabled-switch"
          />
        </el-form-item>
      </div>
    </el-form>

    <template #footer>
      <el-button :disabled="submitting" @click="handleClose">取消</el-button>
      <el-button
        type="primary"
        :loading="submitting"
        data-testid="menu-submit-btn"
        @click="handleSubmit"
      >
        儲存
      </el-button>
    </template>
  </el-dialog>
</template>
