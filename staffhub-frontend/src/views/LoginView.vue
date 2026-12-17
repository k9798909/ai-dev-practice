<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { ApiClientError } from '@/api/client'
import { API_STATUS } from '@/api/types'
import { sanitizeRedirectPath } from '@/router/redirect'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const form = reactive({
  username: '',
  password: '',
})

const fieldErrors = reactive({
  username: '',
  password: '',
})

const formError = ref('')
const errorTraceId = ref('')
const submitting = ref(false)

/**
 * 清除所有表單層級與欄位層級錯誤提示。
 */
function clearErrors(): void {
  fieldErrors.username = ''
  fieldErrors.password = ''
  formError.value = ''
  errorTraceId.value = ''
}

/**
 * 執行前端基本空白驗證，避免送出明顯無效的登入請求。
 */
function validateForm(): boolean {
  clearErrors()
  let valid = true

  if (!form.username.trim()) {
    fieldErrors.username = '請輸入員工帳號'
    valid = false
  }

  if (!form.password.trim()) {
    fieldErrors.password = '請輸入登入密碼'
    valid = false
  }

  return valid
}

/**
 * 處理登入表單提交：串接後端 POST /api/auth/login，依 ADR-003 呈現欄位或業務錯誤，成功後導回安全目標頁。
 */
async function handleSubmit(): Promise<void> {
  if (submitting.value || !validateForm()) {
    return
  }

  submitting.value = true
  try {
    await authStore.login({
      username: form.username.trim(),
      password: form.password,
    })

    const targetPath = sanitizeRedirectPath(route.query.redirect, '/')
    await router.replace(targetPath)
  } catch (error) {
    if (error instanceof ApiClientError) {
      errorTraceId.value = error.traceId

      // status = "02"（輸入參數驗證失敗）：優先將錯誤對應至表單欄位下方
      if (error.status === API_STATUS.VALIDATION_ERROR && error.errors.length > 0) {
        const unmappedMessages: string[] = []
        for (const item of error.errors) {
          if (item.field === 'username') {
            fieldErrors.username = item.message
          } else if (item.field === 'password') {
            fieldErrors.password = item.message
          } else {
            unmappedMessages.push(item.message)
          }
        }
        if (unmappedMessages.length > 0) {
          formError.value = unmappedMessages.join('；')
        }
      } else {
        formError.value = error.message
      }
    } else {
      formError.value = '登入時發生未預期錯誤，請稍後再試'
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="login-page">
    <section class="login-card" aria-labelledby="login-title">
      <header class="login-header">
        <div class="brand-badge">StaffHub</div>
        <h1 id="login-title" class="login-title">企業內部員工系統</h1>
        <p class="login-subtitle">請使用公司核發的員工帳號與密碼登入</p>
      </header>

      <div v-if="formError" class="alert-error" role="alert" data-testid="login-form-error">
        <p>{{ formError }}</p>
        <p v-if="errorTraceId" class="trace-id">追蹤碼：{{ errorTraceId }}</p>
      </div>

      <form class="login-form" novalidate @submit.prevent="handleSubmit">
        <div class="form-group">
          <label class="form-label" for="username">員工帳號</label>
          <input
            id="username"
            v-model="form.username"
            name="username"
            type="text"
            class="form-input"
            :class="{ 'is-invalid': Boolean(fieldErrors.username) }"
            autocomplete="username"
            placeholder="請輸入員工帳號"
            :disabled="submitting"
            @input="fieldErrors.username = ''"
          />
          <p v-if="fieldErrors.username" class="field-error" data-testid="username-error">
            {{ fieldErrors.username }}
          </p>
        </div>

        <div class="form-group">
          <label class="form-label" for="password">登入密碼</label>
          <input
            id="password"
            v-model="form.password"
            name="password"
            type="password"
            class="form-input"
            :class="{ 'is-invalid': Boolean(fieldErrors.password) }"
            autocomplete="current-password"
            placeholder="請輸入登入密碼"
            :disabled="submitting"
            @input="fieldErrors.password = ''"
          />
          <p v-if="fieldErrors.password" class="field-error" data-testid="password-error">
            {{ fieldErrors.password }}
          </p>
        </div>

        <button
          type="submit"
          class="submit-button"
          :disabled="submitting"
          data-testid="login-submit"
        >
          {{ submitting ? '登入中...' : '登入系統' }}
        </button>
      </form>

      <footer class="login-footer">
        <p>登入工作階段受 HttpOnly Session Cookie 與 CSRF 防護保護。</p>
      </footer>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: linear-gradient(135deg, #eef2ff 0%, #f4f6f9 55%, #e2e8f0 100%);
}

.login-card {
  width: 100%;
  max-width: 420px;
  background-color: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 36px 32px;
}

.login-header {
  text-align: center;
  margin-bottom: 28px;
}

.brand-badge {
  display: inline-block;
  padding: 4px 12px;
  border-radius: 999px;
  background-color: var(--color-primary-soft);
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.04em;
  margin-bottom: 12px;
}

.login-title {
  font-size: 24px;
  font-weight: 700;
  color: var(--color-text);
  margin-bottom: 6px;
}

.login-subtitle {
  font-size: 14px;
  color: var(--color-text-secondary);
}

.alert-error {
  margin-bottom: 20px;
  padding: 12px 14px;
  border-radius: var(--radius-sm);
  background-color: var(--color-danger-bg);
  border: 1px solid var(--color-danger-border);
  color: var(--color-danger-text);
  font-size: 14px;
}

.trace-id {
  margin-top: 4px;
  font-size: 12px;
  opacity: 0.85;
  word-break: break-all;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.form-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
}

.form-input {
  width: 100%;
  padding: 10px 12px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  background-color: var(--color-surface);
  color: var(--color-text);
  transition:
    border-color 0.15s ease,
    box-shadow 0.15s ease;
}

.form-input:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(37, 99, 235, 0.15);
}

.form-input.is-invalid {
  border-color: var(--color-danger-text);
}

.form-input:disabled {
  background-color: var(--color-surface-subtle);
  cursor: not-allowed;
}

.field-error {
  font-size: 13px;
  color: var(--color-danger-text);
}

.submit-button {
  margin-top: 6px;
  width: 100%;
  padding: 11px 16px;
  border: none;
  border-radius: var(--radius-sm);
  background-color: var(--color-primary);
  color: #ffffff;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.submit-button:hover:not(:disabled) {
  background-color: var(--color-primary-hover);
}

.submit-button:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.login-footer {
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid var(--color-border);
  text-align: center;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
