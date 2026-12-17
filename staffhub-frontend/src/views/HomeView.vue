<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

import { PERMISSION_CODES, type UserStatus } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

interface PermissionShowcaseItem {
  code: string
  title: string
  description: string
}

const ROLE_LABELS: Record<string, string> = {
  ADMIN: '系統管理員',
  HR: '人資專員',
  MANAGER: '各級主管',
  EMPLOYEE: '一般員工',
}

const STATUS_LABELS: Record<UserStatus, string> = {
  ACTIVE: '啟用中',
  DISABLED: '已停用',
  LOCKED: '已鎖定',
}

const PERMISSION_SHOWCASE: PermissionShowcaseItem[] = [
  {
    code: PERMISSION_CODES.EMPLOYEE_SELF,
    title: '員工自助檢視',
    description: '查詢個人基本資料與在職狀態',
  },
  {
    code: PERMISSION_CODES.EMPLOYEE_DEPT,
    title: '主管部門檢視',
    description: '查詢管轄組織子樹員工資料',
  },
  {
    code: PERMISSION_CODES.EMPLOYEE_MANAGE,
    title: '全公司員工管理',
    description: '查詢全公司員工並新增或編輯主檔',
  },
  {
    code: PERMISSION_CODES.DEPARTMENT_MANAGE,
    title: '組織架構維護',
    description: '維護公司、處、組架構與指派部門主管',
  },
  {
    code: PERMISSION_CODES.SYSTEM_ADMIN,
    title: '系統權限管理',
    description: '帳號啟停、角色配置與權限管理',
  },
]

const router = useRouter()
const authStore = useAuthStore()

const refreshing = ref(false)
const loggingOut = ref(false)
const feedbackMessage = ref('')

const statusText = computed(() => {
  const currentStatus = authStore.user?.status
  return currentStatus ? STATUS_LABELS[currentStatus] : '未知'
})

/**
 * 取得角色代碼對應之中文名稱。
 */
function formatRoleLabel(roleCode: string): string {
  const label = ROLE_LABELS[roleCode]
  return label ? `${roleCode}（${label}）` : roleCode
}

/**
 * 重新向後端驗證目前登入身分（GET /api/auth/me）；若已遭停權或過期則導回登入頁。
 */
async function handleRefreshSession(): Promise<void> {
  if (refreshing.value || loggingOut.value) {
    return
  }

  refreshing.value = true
  feedbackMessage.value = ''
  try {
    const currentUser = await authStore.fetchMe()
    if (!currentUser) {
      await router.replace({ name: 'login' })
      return
    }
    feedbackMessage.value = '已完成即時身分與權限同步。'
  } finally {
    refreshing.value = false
  }
}

/**
 * 主動登出系統並導回登入頁。
 */
async function handleLogout(): Promise<void> {
  if (loggingOut.value) {
    return
  }

  loggingOut.value = true
  try {
    await authStore.logout()
  } catch {
    // authStore.logout() 已於 finally 清空本地狀態，此處仍確保引導回登入頁
  } finally {
    loggingOut.value = false
    await router.replace({ name: 'login' })
  }
}
</script>

<template>
  <div class="home-layout">
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand-group">
          <span class="brand-name">StaffHub</span>
          <span class="brand-divider">/</span>
          <span class="brand-module">企業內部員工系統</span>
        </div>

        <div class="topbar-actions">
          <span v-if="authStore.user" class="current-user-chip" data-testid="topbar-username">
            {{ authStore.user.username }}
          </span>
          <button
            type="button"
            class="btn btn-secondary"
            :disabled="refreshing || loggingOut"
            data-testid="refresh-session-btn"
            @click="handleRefreshSession"
          >
            {{ refreshing ? '驗證中...' : '重新驗證身分' }}
          </button>
          <button
            type="button"
            class="btn btn-danger"
            :disabled="loggingOut"
            data-testid="logout-btn"
            @click="handleLogout"
          >
            {{ loggingOut ? '登出中...' : '登出' }}
          </button>
        </div>
      </div>
    </header>

    <main class="main-content">
      <div v-if="feedbackMessage" class="feedback-banner" role="status" data-testid="feedback-msg">
        {{ feedbackMessage }}
      </div>

      <section v-if="authStore.user" class="card-grid">
        <article class="card">
          <h1 class="card-title">目前登入身分</h1>
          <dl class="info-list">
            <div class="info-row">
              <dt>員工帳號</dt>
              <dd data-testid="profile-username">{{ authStore.user.username }}</dd>
            </div>
            <div class="info-row">
              <dt>使用者編號</dt>
              <dd data-testid="profile-id">#{{ authStore.user.id }}</dd>
            </div>
            <div class="info-row">
              <dt>帳號狀態</dt>
              <dd>
                <span
                  class="status-badge"
                  :class="`status-${authStore.user.status.toLowerCase()}`"
                  data-testid="profile-status"
                >
                  {{ authStore.user.status }}（{{ statusText }}）
                </span>
              </dd>
            </div>
          </dl>
        </article>

        <article class="card">
          <h2 class="card-title">所屬角色與權限碼</h2>

          <div class="badge-section">
            <h3 class="section-label">角色清單（Roles）</h3>
            <div class="badge-list" data-testid="role-list">
              <span
                v-for="role in authStore.roles"
                :key="role"
                class="badge badge-role"
                data-testid="role-badge"
              >
                {{ formatRoleLabel(role) }}
              </span>
              <span v-if="authStore.roles.length === 0" class="empty-text">尚無指派角色</span>
            </div>
          </div>

          <div class="badge-section">
            <h3 class="section-label">權限碼（Permissions）</h3>
            <div class="badge-list" data-testid="permission-list">
              <span
                v-for="permission in authStore.permissions"
                :key="permission"
                class="badge badge-permission"
                data-testid="permission-badge"
              >
                {{ permission }}
              </span>
              <span v-if="authStore.permissions.length === 0" class="empty-text">
                尚無功能權限碼
              </span>
            </div>
          </div>
        </article>
      </section>

      <section class="card permission-showcase" aria-labelledby="permission-showcase-title">
        <div class="showcase-header">
          <h2 id="permission-showcase-title" class="card-title">功能模組權限檢視（hasPermission）</h2>
          <p class="ux-notice" data-testid="ux-security-notice">
            注意：前端依據 <code>hasPermission</code> 顯示或隱藏介面元件僅供使用者體驗（UX），所有受保護資料與操作權限一律由後端強制驗證。
          </p>
        </div>

        <ul class="permission-grid">
          <li
            v-for="item in PERMISSION_SHOWCASE"
            :key="item.code"
            class="permission-item"
            :class="{ 'is-granted': authStore.hasPermission(item.code) }"
            :data-testid="`permission-card-${item.code}`"
          >
            <div class="permission-item-top">
              <strong class="permission-title">{{ item.title }}</strong>
              <span
                class="access-tag"
                :class="authStore.hasPermission(item.code) ? 'tag-granted' : 'tag-denied'"
              >
                {{ authStore.hasPermission(item.code) ? '已授權' : '未授權' }}
              </span>
            </div>
            <p class="permission-desc">{{ item.description }}</p>
            <code class="permission-code">{{ item.code }}</code>
          </li>
        </ul>
      </section>
    </main>
  </div>
</template>

<style scoped>
.home-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.topbar {
  background-color: var(--color-surface);
  border-bottom: 1px solid var(--color-border);
  position: sticky;
  top: 0;
  z-index: 10;
}

.topbar-inner {
  max-width: 1080px;
  margin: 0 auto;
  padding: 14px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.brand-group {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--color-primary);
}

.brand-divider {
  color: var(--color-border-strong);
}

.brand-module {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.topbar-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.current-user-chip {
  padding: 5px 12px;
  border-radius: 999px;
  background-color: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
}

.btn {
  padding: 7px 14px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  border: 1px solid transparent;
  transition:
    background-color 0.15s ease,
    opacity 0.15s ease;
}

.btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.btn-secondary {
  background-color: var(--color-surface);
  border-color: var(--color-border-strong);
  color: var(--color-text);
}

.btn-secondary:hover:not(:disabled) {
  background-color: var(--color-surface-subtle);
}

.btn-danger {
  background-color: var(--color-danger-bg);
  border-color: var(--color-danger-border);
  color: var(--color-danger-text);
}

.btn-danger:hover:not(:disabled) {
  background-color: #fee2e2;
}

.main-content {
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
  padding: 28px 24px 48px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.feedback-banner {
  padding: 12px 16px;
  border-radius: var(--radius-sm);
  background-color: var(--color-success-bg);
  border: 1px solid var(--color-success-border);
  color: var(--color-success-text);
  font-size: 14px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 20px;
}

.card {
  background-color: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-card);
  padding: 24px;
}

.card-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--color-text);
  margin-bottom: 16px;
}

.info-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.info-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--color-border);
}

.info-row:last-child {
  padding-bottom: 0;
  border-bottom: none;
}

.info-row dt {
  font-size: 14px;
  color: var(--color-text-secondary);
}

.info-row dd {
  font-weight: 600;
  color: var(--color-text);
}

.status-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid transparent;
}

.status-active {
  background-color: var(--color-success-bg);
  border-color: var(--color-success-border);
  color: var(--color-success-text);
}

.status-disabled,
.status-locked {
  background-color: var(--color-danger-bg);
  border-color: var(--color-danger-border);
  color: var(--color-danger-text);
}

.badge-section + .badge-section {
  margin-top: 18px;
}

.section-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
  margin-bottom: 8px;
}

.badge-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.badge {
  display: inline-block;
  padding: 4px 10px;
  border-radius: var(--radius-sm);
  font-size: 13px;
  font-weight: 600;
}

.badge-role {
  background-color: var(--color-primary-soft);
  color: var(--color-primary);
}

.badge-permission {
  background-color: var(--color-surface-subtle);
  border: 1px solid var(--color-border-strong);
  color: var(--color-text);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.empty-text {
  font-size: 13px;
  color: var(--color-text-muted);
}

.showcase-header {
  margin-bottom: 18px;
}

.ux-notice {
  padding: 10px 14px;
  border-radius: var(--radius-sm);
  background-color: var(--color-warning-bg);
  border: 1px solid var(--color-warning-border);
  color: var(--color-warning-text);
  font-size: 13px;
}

.permission-grid {
  list-style: none;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 14px;
}

.permission-item {
  padding: 16px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--color-border);
  background-color: var(--color-surface-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.permission-item.is-granted {
  background-color: var(--color-surface);
  border-color: var(--color-success-border);
}

.permission-item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.permission-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--color-text);
}

.access-tag {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
}

.tag-granted {
  background-color: var(--color-success-bg);
  color: var(--color-success-text);
}

.tag-denied {
  background-color: #e2e8f0;
  color: var(--color-text-secondary);
}

.permission-desc {
  font-size: 13px;
  color: var(--color-text-secondary);
}

.permission-code {
  align-self: flex-start;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #eef2ff;
  color: #3730a3;
  font-size: 12px;
}
</style>
