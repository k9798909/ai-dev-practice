<script setup lang="ts">
import { Lock, Refresh, SwitchButton, Unlock } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'

import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'
import { useMetadataStore } from '@/stores/metadata'

const router = useRouter()
const authStore = useAuthStore()
const metadataStore = useMetadataStore()

const capabilityItems = computed(() =>
  metadataStore.permissions.map((perm) => ({
    code: perm.code,
    title: perm.name,
    description: perm.description ?? '',
  })),
)

function formatRoleLabel(roleCode: string): string {
  return metadataStore.getRoleLabel(roleCode)
}

onMounted(() => {
  void metadataStore.fetchAuthMetadata().catch(() => {
    // 錯誤已由全域攔截器提示；此處吞掉未處理的 Rejection 以保持元件穩定渲染
  })
})

const { execute: handleRefreshIdentity, loading: refreshing } = useAsyncAction(async () => {
  const latestUser = await authStore.fetchMe()
  if (!latestUser) {
    await router.replace({ name: 'login' })
    return
  }
  await metadataStore.fetchAuthMetadata(true)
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
          v-for="item in capabilityItems"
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
