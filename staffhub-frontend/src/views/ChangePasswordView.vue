<script setup lang="ts">
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'

import { ApiClientError } from '@/api/client'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const formRef = ref<FormInstance>()
const submitting = ref(false)
const errorMessage = ref('')

const form = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const isForced = computed(() => authStore.mustChangePassword)

const rules: FormRules = {
  currentPassword: [{ required: true, message: '請輸入目前密碼', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '請輸入新密碼', trigger: 'blur' },
    { min: 8, max: 72, message: '新密碼長度須介於 8 至 72 字元之間', trigger: 'blur' },
    {
      pattern: /^(?=.*[A-Za-z])(?=.*\d).+$/,
      message: '新密碼至少須包含英文字母與數字',
      trigger: 'blur',
    },
    {
      validator: (_rule, value: string, callback) => {
        if (value && form.currentPassword && value === form.currentPassword) {
          callback(new Error('新密碼不可與目前密碼相同'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '請再次輸入新密碼', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.newPassword) {
          callback(new Error('兩次輸入的新密碼不一致'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
}

async function handleSubmit(): Promise<void> {
  if (!formRef.value) {
    return
  }
  errorMessage.value = ''
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  submitting.value = true
  try {
    await authStore.changePassword({
      currentPassword: form.currentPassword,
      newPassword: form.newPassword,
    })
    form.currentPassword = ''
    form.newPassword = ''
    form.confirmPassword = ''
    ElMessage.success('密碼已更新，其他裝置已登出')
    await router.replace({ name: 'home' })
  } catch (error) {
    if (error instanceof ApiClientError) {
      errorMessage.value = error.message
    } else {
      errorMessage.value = '修改密碼失敗，請稍後再試'
    }
  } finally {
    submitting.value = false
  }
}

async function handleLogout(): Promise<void> {
  await authStore.logout()
  await router.replace({ name: 'login' })
}
</script>

<template>
  <PageContainer
    title="修改密碼"
    :description="
      isForced
        ? '為保護帳號安全，首次登入或密碼重設後須先完成修改密碼才可繼續使用系統。'
        : '更新密碼後，系統會保留目前裝置登入狀態並自動登出其他裝置。'
    "
  >
    <div class="mx-auto max-w-lg">
      <el-card shadow="never">
        <el-alert
          v-if="isForced"
          type="warning"
          :closable="false"
          show-icon
          class="mb-4"
          title="您必須先修改初始密碼，才能存取其他功能頁面。"
          data-testid="force-change-password-alert"
        />

        <el-alert
          v-if="errorMessage"
          type="error"
          :closable="false"
          show-icon
          class="mb-4"
          :title="errorMessage"
          data-testid="change-password-error"
        />

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          @submit.prevent="handleSubmit"
        >
          <el-form-item label="目前密碼" prop="currentPassword">
            <el-input
              v-model="form.currentPassword"
              type="password"
              show-password
              autocomplete="current-password"
              placeholder="請輸入目前密碼"
              data-testid="input-current-password"
            />
          </el-form-item>

          <el-form-item label="新密碼（8～72 字元，須含英文與數字）" prop="newPassword">
            <el-input
              v-model="form.newPassword"
              type="password"
              show-password
              autocomplete="new-password"
              placeholder="請輸入新密碼"
              data-testid="input-new-password"
            />
          </el-form-item>

          <el-form-item label="確認新密碼" prop="confirmPassword">
            <el-input
              v-model="form.confirmPassword"
              type="password"
              show-password
              autocomplete="new-password"
              placeholder="請再次輸入新密碼"
              data-testid="input-confirm-password"
            />
          </el-form-item>

          <div class="mt-6 flex items-center justify-end gap-2">
            <el-button v-if="isForced" @click="handleLogout">登出</el-button>
            <el-button v-else @click="router.back()">取消</el-button>
            <el-button
              type="primary"
              native-type="submit"
              :loading="submitting"
              data-testid="btn-submit-change-password"
            >
              確認修改
            </el-button>
          </div>
        </el-form>
      </el-card>
    </div>
  </PageContainer>
</template>
