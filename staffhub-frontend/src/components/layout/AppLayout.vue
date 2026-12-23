<script setup lang="ts">
import { ArrowDown, Expand, Fold, SwitchButton, UserFilled } from '@element-plus/icons-vue'
import { useStorage } from '@vueuse/core'
import { ElNotification } from 'element-plus'
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import ThemeToggleButton from '@/components/common/ThemeToggleButton.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useNotificationStream } from '@/composables/useNotificationStream'
import { useAuthStore } from '@/stores/auth'
import { useMenuStore } from '@/stores/menu'
import { useNotificationStore } from '@/stores/notification'
import { resolveNotificationRoute } from '@/utils/notificationRoute'
import NotificationBell from './NotificationBell.vue'
import SidebarMenuItem from './SidebarMenuItem.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const menuStore = useMenuStore()
const notificationStore = useNotificationStore()

let closeNotificationStream: (() => void) | null = null

// 記憶側邊欄展開／收合狀態（@vueuse/core useStorage）
const sidebarCollapsed = useStorage('staffhub-sidebar-collapsed', false)

const activeMenuIndex = computed(() => {
  const path = route.path
  if (path === '/') {
    return '/'
  }
  return path.replace(/\/+$/, '')
})

const defaultOpeneds = computed(() =>
  menuStore.tree.filter((node) => node.menuType === 'DIR').map((node) => `dir-${node.code}`),
)

const breadcrumbItems = computed<string[]>(() => {
  const fromTree = menuStore.getBreadcrumbTitles(route.path)
  if (fromTree.length > 0) {
    return fromTree
  }
  const title = route.meta.title
  return [title ? title.replace(/\s*-\s*StaffHub$/, '') : '總覽首頁']
})

const userInitial = computed(() => (authStore.user?.username?.[0] ?? 'U').toUpperCase())

async function ensureMenusLoaded(): Promise<void> {
  if (!authStore.isAuthenticated || menuStore.loaded) {
    return
  }
  try {
    await menuStore.fetchMenus()
  } catch {
    // 錯誤已由 Axios 全域攔截器提示；避免 Unhandled Rejection
  }
}

async function initNotifications(): Promise<void> {
  if (!authStore.isAuthenticated || authStore.mustChangePassword) {
    return
  }
  await notificationStore.fetchSummary()
  showLoginSummaryPopup()
  if (!closeNotificationStream) {
    const stream = useNotificationStream(router)
    closeNotificationStream = stream.close
  }
}

function showLoginSummaryPopup(): void {
  if (notificationStore.hasShownLoginPopup()) {
    return
  }
  if (notificationStore.pendingActionCount > 0) {
    notificationStore.markLoginPopupShown()
    const count = notificationStore.pendingActionCount
    const notice = ElNotification({
      title: '待處理提醒',
      message: `您有 ${count} 筆待審核事項，點擊前往處理。`,
      type: 'warning',
      position: 'bottom-right',
      duration: 6000,
      onClick: () => {
        notice.close()
        void router.push('/leaves/approvals')
      },
    })
    return
  }
  if (notificationStore.unreadInfoCount > 0) {
    const latest = notificationStore.recentItems.find((item) => !item.read && item.level === 'INFO')
    if (!latest) {
      return
    }
    notificationStore.markLoginPopupShown()
    const notice = ElNotification({
      title: latest.title,
      message: latest.content,
      type: 'info',
      position: 'bottom-right',
      duration: 5000,
      onClick: () => {
        notice.close()
        void notificationStore.markRead(latest.id).catch(() => undefined)
        const target = resolveNotificationRoute(latest)
        if (target) {
          void router.push(target)
        }
      },
    })
  }
}

function teardownNotifications(): void {
  if (closeNotificationStream) {
    closeNotificationStream()
    closeNotificationStream = null
  }
}

onMounted(() => {
  void ensureMenusLoaded()
  void initNotifications()
})

onBeforeUnmount(() => {
  teardownNotifications()
})

watch(
  () => authStore.isAuthenticated,
  (authenticated) => {
    if (authenticated) {
      void ensureMenusLoaded()
      void initNotifications()
    } else {
      teardownNotifications()
      notificationStore.reset()
    }
  },
)

const { execute: handleLogout, loading: loggingOut } = useAsyncAction(async () => {
  teardownNotifications()
  notificationStore.reset()
  try {
    await authStore.logout()
  } finally {
    await router.replace({ name: 'login' })
  }
})

function handleUserCommand(command: string): void {
  if (command === 'profile') {
    void router.push({ name: 'profile' })
  }
}
</script>

<template>
  <div class="sh-app-shell">
    <aside class="sh-sidebar" :class="{ 'sh-sidebar--collapsed': sidebarCollapsed }">
      <div class="sh-sidebar-brand">
        <span class="sh-brand-mark">SH</span>
        <span v-if="!sidebarCollapsed" class="truncate text-lg font-bold">StaffHub</span>
      </div>

      <nav class="sh-nav-scroll" aria-label="主導覽選單">
        <el-menu
          v-loading="menuStore.loading"
          :default-active="activeMenuIndex"
          :default-openeds="defaultOpeneds"
          :collapse="sidebarCollapsed"
          :collapse-transition="false"
          router
          class="sh-el-menu"
        >
          <SidebarMenuItem v-for="node in menuStore.tree" :key="node.id" :node="node" />
        </el-menu>
      </nav>

      <div v-if="!sidebarCollapsed" class="sh-sidebar-footer">
        <div class="sh-sidebar-user">
          <el-avatar :size="36">{{ userInitial }}</el-avatar>
          <div class="min-w-0 flex-1">
            <p class="truncate text-base font-semibold">{{ authStore.user?.username ?? '-' }}</p>
            <p class="sh-muted-text truncate text-sm">{{ authStore.roles.join(' / ') || '-' }}</p>
          </div>
        </div>
      </div>
    </aside>

    <div class="sh-main-column">
      <header class="sh-topbar">
        <div class="flex items-center gap-3">
          <el-button
            data-testid="sidebar-collapse-btn"
            :icon="sidebarCollapsed ? Expand : Fold"
            text
            circle
            :aria-label="sidebarCollapsed ? '展開側邊欄' : '收合側邊欄'"
            @click="sidebarCollapsed = !sidebarCollapsed"
          />
          <el-breadcrumb separator="/">
            <el-breadcrumb-item>StaffHub</el-breadcrumb-item>
            <el-breadcrumb-item v-for="item in breadcrumbItems" :key="item">
              {{ item }}
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="flex items-center gap-3">
          <ThemeToggleButton />

          <NotificationBell />

          <el-dropdown trigger="click" @command="handleUserCommand">
            <el-button data-testid="topbar-user-menu" text>
              <span class="mr-1 font-medium">{{ authStore.user?.username ?? '使用者' }}</span>
              <el-icon><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile" :icon="UserFilled">個人資料</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <el-button
            data-testid="topbar-logout-btn"
            :icon="SwitchButton"
            plain
            size="small"
            :loading="loggingOut"
            aria-label="登出系統"
            @click="handleLogout()"
          >
            登出
          </el-button>
        </div>
      </header>

      <main class="sh-main-scroll">
        <RouterView />
      </main>
    </div>
  </div>
</template>
