<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { computed, reactive, watch } from 'vue'

import {
  DEPARTMENT_UNIT_TYPE_META,
  departmentsApi,
  type DepartmentDetail,
  type DepartmentNode,
  type DepartmentUnitType,
} from '@/api/departments'
import { useFormAction } from '@/composables/useFormAction'

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    mode: 'create' | 'edit'
    initialUnitType?: DepartmentUnitType
    initialParentId?: number | null
    department?: DepartmentDetail | null
    treeNodes: DepartmentNode[]
  }>(),
  {
    initialUnitType: 'COMPANY',
    initialParentId: null,
    department: null,
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [department: DepartmentDetail]
}>()

const form = reactive<{
  code: string
  name: string
  unitType: DepartmentUnitType
  parentId: number | null
}>({
  code: '',
  name: '',
  unitType: 'COMPANY',
  parentId: null,
})

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const dialogTitle = computed(() => {
  if (props.mode === 'edit') {
    return '編輯組織單位'
  }
  const typeLabel = DEPARTMENT_UNIT_TYPE_META[form.unitType].label
  return `新增${typeLabel}`
})

/**
 * 攤平樹狀節點並收集待編輯節點之所有子孫 ID，以排除不合法的上層選項（自身與子孫）。
 */
function flattenTree(nodes: DepartmentNode[]): DepartmentNode[] {
  const result: DepartmentNode[] = []
  const walk = (list: DepartmentNode[]): void => {
    for (const item of list) {
      result.push(item)
      if (item.children.length > 0) {
        walk(item.children)
      }
    }
  }
  walk(nodes)
  return result
}

function collectDescendantIds(nodes: DepartmentNode[], targetId: number): Set<number> {
  const excluded = new Set<number>([targetId])
  const collectChildren = (node: DepartmentNode): void => {
    for (const child of node.children) {
      if (!excluded.has(child.id)) {
        excluded.add(child.id)
        collectChildren(child)
      }
    }
  }
  const findAndCollect = (list: DepartmentNode[]): boolean => {
    for (const node of list) {
      if (node.id === targetId) {
        collectChildren(node)
        return true
      }
      if (findAndCollect(node.children)) {
        return true
      }
    }
    return false
  }
  findAndCollect(nodes)
  return excluded
}

const requiredParentType = computed<DepartmentUnitType | null>(
  () => DEPARTMENT_UNIT_TYPE_META[form.unitType].parentType,
)

/**
 * 依目前層級篩選合法且運作中（ACTIVE）的上層單位下拉選項，編輯時排除自身與子孫節點。
 */
const availableParentOptions = computed<DepartmentNode[]>(() => {
  const expectedParentType = requiredParentType.value
  if (!expectedParentType) {
    return []
  }
  const allNodes = flattenTree(props.treeNodes)
  const excludedIds =
    props.mode === 'edit' && props.department
      ? collectDescendantIds(props.treeNodes, props.department.id)
      : new Set<number>()

  const activeCandidates = allNodes.filter(
    (node) =>
      node.unitType === expectedParentType &&
      node.status === 'ACTIVE' &&
      !excludedIds.has(node.id),
  )

  if (
    props.mode === 'edit' &&
    props.department?.parentId != null &&
    !activeCandidates.some((node) => node.id === props.department!.parentId)
  ) {
    const currentParent = allNodes.find((node) => node.id === props.department!.parentId)
    if (currentParent) {
      return [currentParent, ...activeCandidates]
    }
  }

  return activeCandidates
})

const {
  loading: submitting,
  errorMessage,
  traceId,
  fieldErrors,
  clearFieldError,
  reset: resetFormAction,
  execute: submitAction,
} = useFormAction(async () => {
  if (props.mode === 'create') {
    return departmentsApi.createDepartment({
      code: form.code,
      name: form.name,
      unitType: form.unitType,
      parentId: form.unitType === 'COMPANY' ? null : form.parentId,
    })
  }

  if (!props.department) {
    return undefined
  }
  return departmentsApi.updateDepartment(props.department.id, {
    code: form.code,
    name: form.name,
    parentId: props.department.unitType === 'COMPANY' ? null : form.parentId,
    version: props.department.version,
  })
})

watch(
  () => props.modelValue,
  (opened) => {
    if (!opened) {
      return
    }
    resetFormAction()
    if (props.mode === 'edit' && props.department) {
      form.code = props.department.code
      form.name = props.department.name
      form.unitType = props.department.unitType
      form.parentId = props.department.parentId
    } else {
      form.code = ''
      form.name = ''
      form.unitType = props.initialUnitType ?? 'COMPANY'
      form.parentId = form.unitType === 'COMPANY' ? null : (props.initialParentId ?? null)
    }
  },
  { immediate: true },
)

async function handleSubmit(): Promise<void> {
  const saved = await submitAction()
  if (!saved) {
    return
  }
  ElMessage.success(props.mode === 'create' ? '組織單位已建立' : '組織單位已更新')
  emit('saved', saved)
  dialogVisible.value = false
}
</script>

<template>
  <el-dialog
    v-model="dialogVisible"
    :title="dialogTitle"
    width="520px"
    destroy-on-close
    :close-on-click-modal="!submitting"
    data-testid="department-form-dialog"
  >
    <el-alert
      v-if="errorMessage"
      type="error"
      :closable="false"
      show-icon
      class="mb-4"
      data-testid="department-form-error"
    >
      <template #title>{{ errorMessage }}</template>
      <template v-if="traceId" #default>
        <span class="sh-mono-code">追蹤碼：{{ traceId }}</span>
      </template>
    </el-alert>

    <el-form :model="form" label-position="top" @submit.prevent="handleSubmit">
      <el-form-item label="組織層級" prop="unitType" :error="fieldErrors.unitType">
        <el-tag :type="DEPARTMENT_UNIT_TYPE_META[form.unitType].tagType" effect="light">
          {{ DEPARTMENT_UNIT_TYPE_META[form.unitType].label }}（{{ form.unitType }}）
        </el-tag>
        <span v-if="mode === 'edit'" class="sh-muted-text ml-2">建立後不可變更層級</span>
      </el-form-item>

      <el-form-item
        v-if="requiredParentType"
        :label="`上層${DEPARTMENT_UNIT_TYPE_META[requiredParentType].label}`"
        prop="parentId"
        :error="fieldErrors.parentId"
        required
      >
        <el-select
          v-model="form.parentId"
          class="w-full"
          filterable
          :placeholder="`請選擇上層${DEPARTMENT_UNIT_TYPE_META[requiredParentType].label}`"
          data-testid="department-parent-select"
          @change="clearFieldError('parentId')"
        >
          <el-option
            v-for="option in availableParentOptions"
            :key="option.id"
            :label="`${option.name}（${option.code}）${option.status === 'INACTIVE' ? ' [已停用]' : ''}`"
            :value="option.id"
            :disabled="option.status !== 'ACTIVE'"
          />
        </el-select>
      </el-form-item>

      <el-form-item label="組織代碼" prop="code" :error="fieldErrors.code" required>
        <el-input
          v-model="form.code"
          maxlength="32"
          placeholder="例如 HQ、HR-DIV、RD-BE（自動轉大寫）"
          data-testid="department-code-input"
          @input="clearFieldError('code')"
        />
      </el-form-item>

      <el-form-item label="組織名稱" prop="name" :error="fieldErrors.name" required>
        <el-input
          v-model="form.name"
          maxlength="100"
          placeholder="例如 總公司、研發處、後端組"
          data-testid="department-name-input"
          @input="clearFieldError('name')"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button :disabled="submitting" @click="dialogVisible = false">取消</el-button>
      <el-button
        type="primary"
        :loading="submitting"
        data-testid="department-submit-btn"
        @click="handleSubmit"
      >
        {{ mode === 'create' ? '建立單位' : '儲存變更' }}
      </el-button>
    </template>
  </el-dialog>
</template>
