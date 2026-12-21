<script setup lang="ts">
import { Lock, User } from '@element-plus/icons-vue'
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import ThemeToggleButton from '@/components/common/ThemeToggleButton.vue'
import { useFormAction } from '@/composables/useFormAction'
import { sanitizeRedirectPath } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const formRef = ref<FormInstance>()
const form = reactive({
  username: '',
  password: '',
})

const rules: FormRules<typeof form> = {
  username: [{ required: true, whitespace: true, message: '請輸入員工帳號', trigger: 'blur' }],
  password: [{ required: true, whitespace: true, message: '請輸入登入密碼', trigger: 'blur' }],
}

// 統一由 useFormAction 管理 loading、後端 "02" 欄位錯誤映射與 "03" 錯誤訊息，頁面不手寫 try/catch
const {
  execute: submitLogin,
  loading,
  errorMessage,
  traceId,
  fieldErrors,
  clearFieldError,
  reset,
} = useFormAction(() =>
  authStore.login({
    username: form.username.trim(),
    password: form.password,
  }),
)

function handleUsernameInput(value: string): void {
  // 登入帳號輸入／貼上時即時轉為小寫顯示，所見即所得並相容手機鍵盤自動首字大寫
  form.username = value.toLowerCase()
  clearFieldError('username')
}

async function handleSubmit(): Promise<void> {
  reset()

  const valid = await formRef.value
    ?.validate()
    .then(() => true)
    .catch(() => false)
  if (!valid) {
    return
  }

  const user = await submitLogin()
  if (!user) {
    return
  }

  const target = sanitizeRedirectPath(route.query.redirect, '/')
  await router.replace(target)
}
</script>

<template>
  <main class="sh-auth-page">
    <div class="sh-auth-toolbar">
      <ThemeToggleButton />
    </div>

    <el-card class="sh-auth-card" shadow="never">
      <template #header>
        <div class="space-y-1 text-center">
          <div class="flex items-center justify-center gap-2">
            <span class="sh-brand-mark">SH</span>
            <span class="text-lg font-bold">StaffHub</span>
          </div>
          <h1 class="sh-page-title pt-2">企業內部員工系統</h1>
          <p class="sh-page-subtitle">請輸入您的員工帳號與密碼進行登入</p>
        </div>
      </template>

      <el-alert
        v-if="errorMessage"
        data-testid="login-form-error"
        type="error"
        :title="errorMessage"
        :description="traceId ? `追蹤碼：${traceId}` : undefined"
        :closable="false"
        show-icon
        class="mb-5"
      />

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="large"
        @submit.prevent="handleSubmit"
      >
        <el-form-item label="員工帳號" prop="username" :error="fieldErrors.username">
          <el-input
            id="username"
            v-model="form.username"
            :prefix-icon="User"
            autocomplete="username"
            autocapitalize="none"
            placeholder="請輸入帳號（例如 admin / hr / manager / employee）"
            :disabled="loading"
            @input="handleUsernameInput"
          />
        </el-form-item>

        <el-form-item label="登入密碼" prop="password" :error="fieldErrors.password">
          <el-input
            id="password"
            v-model="form.password"
            type="password"
            :prefix-icon="Lock"
            autocomplete="current-password"
            placeholder="請輸入密碼"
            show-password
            :disabled="loading"
            @input="clearFieldError('password')"
          />
        </el-form-item>

        <el-form-item class="mt-6 mb-0">
          <el-button
            data-testid="login-submit"
            type="primary"
            native-type="submit"
            :loading="loading"
            class="w-full"
          >
            {{ loading ? '登入驗證中...' : '登入系統' }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </main>
</template>
