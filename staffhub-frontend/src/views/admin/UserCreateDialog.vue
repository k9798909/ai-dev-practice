<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref, watch } from 'vue'

import {
  adminApi,
  ROLE_DISPLAY_NAMES,
  type AdminUserDetail,
  type AvailableEmployeeOption,
  type RoleWithPermissions,
} from '@/api/admin'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  modelValue: boolean
  roles: RoleWithPermissions[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [user: AdminUserDetail]
}>()

const USERNAME_PATTERN = /^[a-z0-9][a-z0-9._-]{2,63}$/

const formRef = ref<FormInstance>()
const availableEmployees = ref<AvailableEmployeeOption[]>([])
const loadingEmployees = ref(false)

const form = reactive({
  username: '',
  initialPassword: '',
  roleCodes: ['EMPLOYEE'] as string[],
  employeeId: null as number | null,
})

const rules: FormRules<typeof form> = {
  username: [
    { required: true, whitespace: true, message: '請輸入登入帳號', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        const trimmed = (value ?? '').trim()
        if (!USERNAME_PATTERN.test(trimmed)) {
          callback(
            new Error('須為 3～64 字元，僅允許小寫英數字、.、-、_，且開頭須為小寫英數字（不接受大寫）'),
          )
          return
        }
        callback()
      },
      trigger: ['blur', 'change'],
    },
  ],
  initialPassword: [
    { required: true, whitespace: true, message: '請輸入初始密碼', trigger: 'blur' },
    { min: 8, max: 72, message: '密碼長度須介於 8 到 72 字元', trigger: 'blur' },
  ],
  roleCodes: [
    {
      type: 'array',
      required: true,
      min: 1,
      message: '至少須指派一個角色',
      trigger: 'change',
    },
  ],
}

const {
  loading: submitting,
  errorMessage,
  traceId,
  fieldErrors,
  clearFieldError,
  reset: resetErrors,
  execute: submitCreate,
} = useFormAction(async () => {
  const created = await adminApi.createUser({
    username: form.username.trim(),
    initialPassword: form.initialPassword,
    roleCodes: form.roleCodes,
    employeeId: form.employeeId,
  })
  emit('saved', created)
  emit('update:modelValue', false)
  return created
})

async function loadAvailableEmployees(): Promise<void> {
  loadingEmployees.value = true
  try {
    availableEmployees.value = await adminApi.listAvailableEmployees()
  } catch {
    availableEmployees.value = []
  } finally {
    loadingEmployees.value = false
  }
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      resetErrors()
      form.username = ''
      form.initialPassword = ''
      form.roleCodes = ['EMPLOYEE']
      form.employeeId = null
      formRef.value?.clearValidate()
      void loadAvailableEmployees()
    }
  },
)

async function handleSubmit(): Promise<void> {
  const valid = await formRef.value
    ?.validate()
    .then(() => true)
    .catch(() => false)
  if (!valid) {
    return
  }
  await submitCreate()
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="開通系統帳號"
    width="520px"
    destroy-on-close
    data-testid="user-create-dialog"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-alert
      v-if="errorMessage"
      :title="errorMessage"
      :description="traceId ? `追蹤碼：${traceId}` : undefined"
      type="error"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-width="96px"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="登入帳號" prop="username" :error="fieldErrors.username">
        <el-input
          v-model="form.username"
          data-testid="input-create-username"
          placeholder="例如 wang.ming（僅限小寫英數字與 . - _）"
          autocomplete="off"
          :disabled="submitting"
          @input="clearFieldError('username')"
        />
      </el-form-item>

      <el-form-item label="初始密碼" prop="initialPassword" :error="fieldErrors.initialPassword">
        <el-input
          v-model="form.initialPassword"
          data-testid="input-create-password"
          type="password"
          show-password
          autocomplete="new-password"
          placeholder="請輸入 8～72 字元初始密碼"
          :disabled="submitting"
          @input="clearFieldError('initialPassword')"
        />
      </el-form-item>

      <el-form-item label="指派角色" prop="roleCodes" :error="fieldErrors.roleCodes">
        <el-checkbox-group
          v-model="form.roleCodes"
          :disabled="submitting"
          @change="clearFieldError('roleCodes')"
        >
          <el-checkbox v-for="role in roles" :key="role.code" :value="role.code">
            {{ role.name || ROLE_DISPLAY_NAMES[role.code] || role.code }}（{{ role.code }}）
          </el-checkbox>
        </el-checkbox-group>
      </el-form-item>

      <el-form-item label="綁定員工" prop="employeeId" :error="fieldErrors.employeeId">
        <el-select
          v-model="form.employeeId"
          clearable
          filterable
          :loading="loadingEmployees"
          :disabled="submitting"
          placeholder="選填：直接綁定尚未建立帳號的員工"
          class="w-full"
          data-testid="select-bind-employee"
        >
          <el-option
            v-for="emp in availableEmployees"
            :key="emp.id"
            :label="`${emp.employeeNo} ${emp.fullName}${emp.departmentName ? `（${emp.departmentName}）` : ''}`"
            :value="emp.id"
          />
        </el-select>
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="flex justify-end gap-2">
        <el-button :disabled="submitting" @click="emit('update:modelValue', false)">取消</el-button>
        <el-button
          type="primary"
          data-testid="btn-submit-create-user"
          :loading="submitting"
          @click="handleSubmit"
        >
          確認開通
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
