<script setup lang="ts">
import { Lock, Refresh, SwitchButton, Unlock } from '@element-plus/icons-vue'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

import { PERMISSION_CODES, type UserStatus } from '@/api/types'
import { useAsyncAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const feedbackMessage = ref('')

const ROLE_LABELS: Record<string, string> = {
  ADMIN: '系統管理員',
  HR: '人資專員',
  MANAGER: '各級主管',
  EMPLOYEE: '一般員工',
}

const STATUS_META: Record<UserStatus, { label: string; type: 'success' | 'danger' | 'warning' }> = {
  ACTIVE: { label: '啟用中（ACTIVE）', type: 'success' },
  DISABLED: { label: '已停用（DISABLED）', type: 'danger' },
  LOCKED: { label: '已鎖定（LOCKED）', type: 'warning' },
}

const CAPABILITY_ITEMS = [
  {
    code: PERMISSION_CODES.EMPLOYEE_SELF,
    title: '員工自助檢視',
    description: '查詢本人基本資料與在職狀態',
  },
  {
    code: PERMISSION_CODES.EMPLOYEE_DEPT,
    title: '主管組織檢視',
    description: '查詢管轄組織節點與子單位員工資料',
  },
  {
    code: PERMISSION_CODES.EMPLOYEE_MANAGE,
    title: '全公司員工管理',
    description: '新增、編輯與維護全公司員工主檔',
  },
  {
    code: PERMISSION_CODES.DEPARTMENT_MANAGE,
    title: '組織部門管理',
    description: '維護公司→處→組架構與指派部門主管',
  },
  {
    code: PERMISSION_CODES.SYSTEM_ADMIN,
    title: '系統與權限管理',
    description: '管理帳號啟停、角色配置與系統安全設定',
  },
] as const

const statusMeta = computed(() => {
  const status = authStore.user?.status
  return status ? STATUS_META[status] : { label: '未知狀態', type: 'warning' as const }
})

function formatRoleLabel(roleCode: string): string {
  const name = ROLE_LABELS[roleCode]
  return name ? `${roleCode}（${name}）` : roleCode
}

const { execute: handleRefreshIdentity, loading: refreshing } = useAsyncAction(async () => {
  feedbackMessage.value = ''
  const latestUser = await authStore.fetchMe()
  if (!latestUser) {
    await router.replace({ name: 'login' })
    return
  }
  feedbackMessage.value = '已完成即時身分與權限同步。'
})

const { execute: handleLogout, loading: loggingOut } = useAsyncAction(async () => {
  await authStore.logout()
  await router.replace({ name: 'login' })
})
</script>

<template>
  <div class="min-h-screen bg-slate-100">
    <header class="border-b border-slate-200 bg-white">
      <div class="mx-auto flex max-w-5xl items-center justify-between px-6 py-4">
        <div class="flex items-center gap-3">
          <span class="rounded-lg bg-blue-600 px-2.5 py-1 text-xs font-bold tracking-wider text-white">
            StaffHub
          </span>
          <span class="text-base font-semibold text-slate-800">企業內部員工系統</span>
        </div>

        <div class="flex items-center gap-3">
          <el-button
            data-testid="refresh-session-btn"
            :icon="Refresh"
            :loading="refreshing"
            :disabled="loggingOut"
            @click="handleRefreshIdentity"
          >
            重新驗證身分
          </el-button>
          <el-button
            data-testid="logout-btn"
            type="danger"
            plain
            :icon="SwitchButton"
            :loading="loggingOut"
            :disabled="refreshing"
            @click="handleLogout"
          >
            登出
          </el-button>
        </div>
      </div>
    </header>

    <main class="mx-auto max-w-5xl space-y-6 px-6 py-8">
      <el-alert
        v-if="feedbackMessage"
        data-testid="feedback-msg"
        type="success"
        :title="feedbackMessage"
        show-icon
        closable
        @close="feedbackMessage = ''"
      />

      <el-card shadow="never" class="rounded-xl">
        <template #header>
          <div class="flex items-center justify-between">
            <span class="text-base font-semibold text-slate-900">目前登入身分摘要</span>
            <el-tag data-testid="profile-status" :type="statusMeta.type" effect="light">
              {{ statusMeta.label }}
            </el-tag>
          </div>
        </template>

        <el-descriptions :column="2" border>
          <el-descriptions-item label="員工帳號">
            <span data-testid="profile-username" class="font-semibold text-slate-900">
              {{ authStore.user?.username ?? '-' }}
            </span>
          </el-descriptions-item>

          <el-descriptions-item label="使用者編號">
            <span data-testid="profile-id" class="font-mono text-slate-700">
              #{{ authStore.user?.id ?? '-' }}
            </span>
          </el-descriptions-item>

          <el-descriptions-item label="所屬角色" :span="2">
            <div class="flex flex-wrap gap-2">
              <el-tag
                v-for="role in authStore.roles"
                :key="role"
                data-testid="role-badge"
                type="primary"
                effect="light"
              >
                {{ formatRoleLabel(role) }}
              </el-tag>
              <span v-if="authStore.roles.length === 0" class="text-sm text-slate-400">
                尚未指派角色
              </span>
            </div>
          </el-descriptions-item>

          <el-descriptions-item label="細粒度功能權限碼" :span="2">
            <div class="flex flex-wrap gap-2">
              <el-tag
                v-for="code in authStore.permissions"
                :key="code"
                data-testid="permission-badge"
                type="info"
                effect="plain"
                class="font-mono"
              >
                {{ code }}
              </el-tag>
              <span v-if="authStore.permissions.length === 0" class="text-sm text-slate-400">
                無任何權限碼
              </span>
            </div>
          </el-descriptions-item>
        </el-descriptions>
      </el-card>

      <el-card shadow="never" class="rounded-xl">
        <template #header>
          <span class="text-base font-semibold text-slate-900">功能權限矩陣檢視（hasPermission）</span>
        </template>

        <el-alert
          data-testid="ux-security-notice"
          type="info"
          :closable="false"
          show-icon
          title="安全邊界說明：前端介面權限判斷僅供使用者體驗（UX）顯示控制，所有 API 存取與資料歸屬皆由後端強制鑑權把關。"
          class="mb-5"
        />

        <div class="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
          <div
            v-for="item in CAPABILITY_ITEMS"
            :key="item.code"
            :data-testid="`permission-card-${item.code}`"
            class="flex flex-col justify-between rounded-lg border p-4 transition-colors"
            :class="
              authStore.hasPermission(item.code)
                ? 'border-emerald-200 bg-emerald-50/50'
                : 'border-slate-200 bg-slate-50/70 opacity-75'
            "
          >
            <div class="space-y-1.5">
              <div class="flex items-center justify-between gap-2">
                <span class="font-semibold text-slate-900">{{ item.title }}</span>
                <el-tag
                  size="small"
                  :type="authStore.hasPermission(item.code) ? 'success' : 'info'"
                >
                  <span class="inline-flex items-center gap-1">
                    <el-icon>
                      <Unlock v-if="authStore.hasPermission(item.code)" />
                      <Lock v-else />
                    </el-icon>
                    {{ authStore.hasPermission(item.code) ? '已授權' : '未授權' }}
                  </span>
                </el-tag>
              </div>
              <p class="text-sm text-slate-600">{{ item.description }}</p>
            </div>
            <p class="mt-3 font-mono text-xs text-slate-500">{{ item.code }}</p>
          </div>
        </div>
      </el-card>
    </main>
  </div>
</template>
