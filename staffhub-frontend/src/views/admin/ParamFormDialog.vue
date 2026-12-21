<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'

import { paramsApi, type SysParamItem } from '@/api/params'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  visible: boolean
  editingItem: SysParamItem | null
  existingGroups: string[]
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  saved: [groupCode: string]
}>()

const formRef = ref<FormInstance>()

const form = reactive({
  groupCode: '',
  paramKey: '',
  paramLabel: '',
  sortOrder: 0,
  description: '',
})

const isEditMode = computed(() => props.editingItem !== null)
const isSystemProtected = computed(() => props.editingItem?.isSystem === true)
const dialogTitle = computed(() => (isEditMode.value ? '編輯系統參數' : '新增系統參數'))

const rules: FormRules = {
  groupCode: [
    { required: true, message: '請輸入群組代碼', trigger: 'blur' },
    {
      pattern: /^[a-z0-9][a-z0-9_-]{1,63}$/,
      message: '僅允許小寫英數字、底線與連字號（長度 2～64）',
      trigger: 'blur',
    },
  ],
  paramKey: [
    { required: true, message: '請輸入參數鍵值', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/,
      message: '僅允許英數字、底線、連字號與點（長度 1～64）',
      trigger: 'blur',
    },
  ],
  paramLabel: [
    { required: true, message: '請輸入繁體中文顯示名稱', trigger: 'blur' },
    { max: 120, message: '長度不可超過 120 字元', trigger: 'blur' },
  ],
  description: [{ max: 255, message: '說明不可超過 255 字元', trigger: 'blur' }],
}

watch(
  () => props.visible,
  (open) => {
    if (!open) {
      return
    }
    if (props.editingItem) {
      form.groupCode = props.editingItem.groupCode
      form.paramKey = props.editingItem.paramKey
      form.paramLabel = props.editingItem.paramLabel
      form.sortOrder = props.editingItem.sortOrder
      form.description = props.editingItem.description ?? ''
    } else {
      form.groupCode = ''
      form.paramKey = ''
      form.paramLabel = ''
      form.sortOrder = 0
      form.description = ''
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
    groupCode: form.groupCode.trim(),
    paramKey: form.paramKey.trim(),
    paramLabel: form.paramLabel.trim(),
    sortOrder: form.sortOrder,
    description: form.description.trim() || null,
  }

  if (props.editingItem) {
    await paramsApi.updateParam(props.editingItem.id, {
      ...payload,
      version: props.editingItem.version,
    })
  } else {
    await paramsApi.createParam(payload)
  }

  emit('saved', payload.groupCode)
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
    width="520px"
    destroy-on-close
    @update:model-value="handleClose"
  >
    <el-alert
      v-if="isSystemProtected"
      type="warning"
      :closable="false"
      show-icon
      title="系統核心參數受保護：僅允許調整顯示名稱、排序與說明，不可變更群組代碼或參數鍵值。"
      class="mb-4"
    />

    <el-alert
      v-if="errorMessage"
      type="error"
      :closable="false"
      show-icon
      :title="errorMessage"
      class="mb-4"
      data-testid="param-form-error"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-width="100px" @submit.prevent="handleSubmit">
      <el-form-item label="群組代碼" prop="groupCode" :error="fieldErrors.groupCode">
        <el-select
          v-if="!isSystemProtected"
          v-model="form.groupCode"
          filterable
          allow-create
          default-first-option
          placeholder="例如：employee_status 或輸入新群組"
          class="w-full"
          data-testid="param-group-input"
          @change="clearFieldError('groupCode')"
        >
          <el-option v-for="group in existingGroups" :key="group" :label="group" :value="group" />
        </el-select>
        <el-input
          v-else
          v-model="form.groupCode"
          disabled
          data-testid="param-group-input"
        />
      </el-form-item>

      <el-form-item label="參數鍵值" prop="paramKey" :error="fieldErrors.paramKey">
        <el-input
          v-model="form.paramKey"
          :disabled="isSystemProtected"
          placeholder="例如：ACTIVE"
          data-testid="param-key-input"
          @input="clearFieldError('paramKey')"
        />
      </el-form-item>

      <el-form-item label="顯示名稱" prop="paramLabel" :error="fieldErrors.paramLabel">
        <el-input
          v-model="form.paramLabel"
          placeholder="例如：在職"
          data-testid="param-label-input"
          @input="clearFieldError('paramLabel')"
        />
      </el-form-item>

      <el-form-item label="排序值" prop="sortOrder" :error="fieldErrors.sortOrder">
        <el-input-number
          v-model="form.sortOrder"
          :min="0"
          :max="9999"
          data-testid="param-sort-input"
          @change="clearFieldError('sortOrder')"
        />
      </el-form-item>

      <el-form-item label="用途說明" prop="description" :error="fieldErrors.description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="255"
          show-word-limit
          placeholder="選填，說明此參數的用途"
          data-testid="param-desc-input"
          @input="clearFieldError('description')"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button :disabled="submitting" @click="handleClose">取消</el-button>
      <el-button type="primary" :loading="submitting" data-testid="param-submit-btn" @click="handleSubmit">
        儲存
      </el-button>
    </template>
  </el-dialog>
</template>
