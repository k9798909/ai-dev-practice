<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref, watch } from 'vue'

import { adminApi, type AdminUserDetail, type AdminUserListItem } from '@/api/admin'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  modelValue: boolean
  user: AdminUserListItem | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [user: AdminUserDetail]
}>()

const formRef = ref<FormInstance>()
const form = reactive({
  newPassword: '',
  confirmPassword: '',
})

const rules: FormRules<typeof form> = {
  newPassword: [
    { required: true, whitespace: true, message: '請輸入新密碼', trigger: 'blur' },
    { min: 8, max: 72, message: '密碼長度須介於 8 到 72 字元', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, whitespace: true, message: '請再次輸入新密碼', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.newPassword) {
          callback(new Error('兩次輸入的密碼不一致'))
          return
        }
        callback()
      },
      trigger: ['blur', 'change'],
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
  execute: submitResetPassword,
} = useFormAction(async () => {
  if (!props.user) {
    return
  }
  const saved = await adminApi.resetUserPassword(props.user.id, {
    newPassword: form.newPassword,
    version: props.user.version,
  })
  emit('saved', saved)
  emit('update:modelValue', false)
  return saved
})

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      resetErrors()
      form.newPassword = ''
      form.confirmPassword = ''
      formRef.value?.clearValidate()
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
  await submitResetPassword()
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="重設帳號密碼"
    width="460px"
    destroy-on-close
    data-testid="user-reset-password-dialog"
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

    <el-alert
      title="重設密碼後，該帳號既有所有活躍 Session 將立即失效，舊密碼將無法再登入。"
      type="warning"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-form
      v-if="user"
      ref="formRef"
      :model="form"
      :rules="rules"
      label-width="96px"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="登入帳號">
        <span class="sh-mono-code font-semibold">{{ user.username }}</span>
      </el-form-item>

      <el-form-item label="新密碼" prop="newPassword" :error="fieldErrors.newPassword">
        <el-input
          v-model="form.newPassword"
          data-testid="input-reset-password"
          type="password"
          show-password
          autocomplete="new-password"
          placeholder="請輸入 8～72 字元新密碼"
          :disabled="submitting"
          @input="clearFieldError('newPassword')"
        />
      </el-form-item>

      <el-form-item label="確認新密碼" prop="confirmPassword">
        <el-input
          v-model="form.confirmPassword"
          data-testid="input-reset-password-confirm"
          type="password"
          show-password
          autocomplete="new-password"
          placeholder="請再次輸入新密碼"
          :disabled="submitting"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="flex justify-end gap-2">
        <el-button :disabled="submitting" @click="emit('update:modelValue', false)">取消</el-button>
        <el-button
          type="primary"
          data-testid="btn-submit-reset-password"
          :loading="submitting"
          @click="handleSubmit"
        >
          確認重設
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
