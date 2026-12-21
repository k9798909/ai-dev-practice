<script setup lang="ts">
import { Lock, Refresh, SwitchButton, Unlock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'

import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const ROLE_LABELS: Record<string, string> = {
  IT_ADMIN: '資訊系統管理員',
  HR_MANAGER: '人資主管',
  HR_STAFF: '人資專員',
  MANAGER: '各級主管',
  EMPLOYEE: '一般員工',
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
    code: PERMISSION_CODES.EMPLOYEE_READ,
    title: '全公司員工查詢',
    description: '唯讀檢視全公司員工主檔與通訊資料',
  },
  {
    code: PERMISSION_CODES.EMPLOYEE_WRITE,
    title: '全公司員工維護',
    description: '新增、編輯全公司員工主檔與變更在職狀態',
  },
  {
    code: PERMISSION_CODES.DEPARTMENT_READ,
    title: '組織架構查詢',
    description: '檢視全公司組織架構（含已停用部門選項）',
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

function formatRoleLabel(roleCode: string): string {
  const name = ROLE_LABELS[roleCode]
  return name ? `${roleCode}（${name}）` : roleCode
}

const { execute: handleRefreshIdentity, loading: refreshing } = useAsyncAction(async () => {
  const latestUser = await authStore.fetchMe()
  if (!latestUser) {
    await router.replace({ name: 'login' })
    return
  }
  ElMessage.success('已完成即時身分與權限同步')
})

const { execute: handleLogout, loading: loggingOut } = useAsyncAction(async () => {
  try {
    await authStore.logout()
  } finally {
    await router.replace({ name: 'login' })
  }
})
</script>

<template>
  <PageContainer title="個人身分與權限總覽" description="檢視目前登入工作階段、所屬角色與功能權限範圍">
    <template #actions>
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
    </template>

    <el-card shadow="never" class="sh-surface-card">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="sh-card-title">目前登入身分摘要</span>
          <StatusTag data-testid="profile-status" :status="authStore.user?.status" show-code />
        </div>
      </template>

      <el-descriptions :column="2" border>
        <el-descriptions-item label="員工帳號">
          <span data-testid="profile-username" class="font-semibold">
            {{ authStore.user?.username ?? '-' }}
          </span>
        </el-descriptions-item>

        <el-descriptions-item label="使用者編號">
          <span data-testid="profile-id" class="sh-mono-code">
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
            <span v-if="authStore.roles.length === 0" class="sh-muted-text">尚未指派角色</span>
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
              class="sh-mono-code"
            >
              {{ code }}
            </el-tag>
            <span v-if="authStore.permissions.length === 0" class="sh-muted-text">無任何權限碼</span>
          </div>
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card shadow="never" class="sh-surface-card">
      <template #header>
        <span class="sh-card-title">功能權限矩陣檢視（hasPermission）</span>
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
          class="sh-capability-card"
          :class="{ 'sh-capability-card--granted': authStore.hasPermission(item.code) }"
        >
          <div class="space-y-1.5">
            <div class="flex items-center justify-between gap-2">
              <span class="font-semibold">{{ item.title }}</span>
              <el-tag size="small" :type="authStore.hasPermission(item.code) ? 'success' : 'info'">
                <span class="inline-flex items-center gap-1">
                  <el-icon>
                    <Unlock v-if="authStore.hasPermission(item.code)" />
                    <Lock v-else />
                  </el-icon>
                  {{ authStore.hasPermission(item.code) ? '已授權' : '未授權' }}
                </span>
              </el-tag>
            </div>
            <p class="sh-muted-text">{{ item.description }}</p>
          </div>
          <p class="sh-mono-code sh-muted-text mt-3">{{ item.code }}</p>
        </div>
      </div>
    </el-card>
  </PageContainer>
</template>
