<script setup lang="ts">
import {
  ArrowDown,
  Expand,
  Fold,
  HomeFilled,
  Key,
  List,
  OfficeBuilding,
  Setting,
  SwitchButton,
  User,
  UserFilled,
} from '@element-plus/icons-vue'
import { useStorage } from '@vueuse/core'
import { computed, type Component } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'

import { PERMISSION_CODES } from '@/api/types'
import ThemeToggleButton from '@/components/common/ThemeToggleButton.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'

interface SidebarNavItem {
  key: string
  label: string
  to?: string
  icon: Component
  requiredAnyPermissions?: readonly string[]
  comingSoon?: boolean
}

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

// 記憶側邊欄展開／收合狀態（@vueuse/core useStorage）
const sidebarCollapsed = useStorage('staffhub-sidebar-collapsed', false)

const NAV_ITEMS: readonly SidebarNavItem[] = [
  {
    key: 'home',
    label: '總覽首頁',
    to: '/',
    icon: HomeFilled,
  },
  {
    key: 'departments',
    label: '組織架構',
    to: '/departments',
    icon: OfficeBuilding,
  },
  {
    key: 'employees',
    label: '員工管理',
    to: '/employees',
    icon: User,
    requiredAnyPermissions: [PERMISSION_CODES.EMPLOYEE_READ, PERMISSION_CODES.EMPLOYEE_DEPT],
  },
  {
    key: 'profile',
    label: '個人資料',
    to: '/profile',
    icon: UserFilled,
  },
  {
    key: 'admin-users',
    label: '帳號管理',
    to: '/admin/users',
    icon: Key,
    requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
  },
  {
    key: 'system',
    label: '角色與權限',
    to: '/admin/roles',
    icon: Setting,
    requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
  },
  {
    key: 'admin-params',
    label: '參數維護',
    to: '/admin/params',
    icon: List,
    requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
  },
]

const visibleNavItems = computed(() =>
  NAV_ITEMS.filter((item) => {
    if (!item.requiredAnyPermissions || item.requiredAnyPermissions.length === 0) {
      return true
    }
    return item.requiredAnyPermissions.some((code) => authStore.hasPermission(code))
  }),
)

const currentPageTitle = computed(() => {
  const title = route.meta.title
  return title ? title.replace(/\s*-\s*StaffHub$/, '') : '總覽首頁'
})

const userInitial = computed(() => (authStore.user?.username?.[0] ?? 'U').toUpperCase())

function isNavItemActive(to: string): boolean {
  if (to === '/') {
    return route.path === '/'
  }
  return route.path === to || route.path.startsWith(`${to}/`)
}

const { execute: handleLogout, loading: loggingOut } = useAsyncAction(async () => {
  try {
    await authStore.logout()
  } finally {
    await router.replace({ name: 'login' })
  }
})

function handleUserCommand(command: string): void {
  if (command === 'profile') {
    void router.push({ name: 'profile' })
    return
  }
  if (command === 'logout') {
    void handleLogout()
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

      <nav class="sh-nav-list" aria-label="主導覽選單">
        <template v-for="item in visibleNavItems" :key="item.key">
          <el-tooltip
            v-if="item.to && !item.comingSoon"
            :content="item.label"
            placement="right"
            :disabled="!sidebarCollapsed"
          >
            <RouterLink
              :to="item.to"
              class="sh-nav-item"
              :class="{ 'sh-nav-item--active': isNavItemActive(item.to) }"
              :aria-label="item.label"
              :data-testid="`nav-item-${item.key}`"
            >
              <el-icon :size="20">
                <component :is="item.icon" />
              </el-icon>
              <span v-if="!sidebarCollapsed" class="truncate">{{ item.label }}</span>
            </RouterLink>
          </el-tooltip>

          <el-tooltip
            v-else
            :content="`${item.label}（規劃中）`"
            placement="right"
            :disabled="!sidebarCollapsed"
          >
            <div
              class="sh-nav-item sh-nav-item--disabled"
              :data-testid="`nav-item-${item.key}`"
              aria-disabled="true"
            >
              <el-icon :size="20">
                <component :is="item.icon" />
              </el-icon>
              <span v-if="!sidebarCollapsed" class="flex-1 truncate">{{ item.label }}</span>
              <el-tag v-if="!sidebarCollapsed" size="small" type="info" effect="plain">
                即將上線
              </el-tag>
            </div>
          </el-tooltip>
        </template>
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
            <el-breadcrumb-item>{{ currentPageTitle }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="flex items-center gap-3">
          <ThemeToggleButton />

          <el-dropdown trigger="click" @command="handleUserCommand">
            <el-button data-testid="topbar-user-menu" text :loading="loggingOut">
              <span class="mr-1 font-medium">{{ authStore.user?.username ?? '使用者' }}</span>
              <el-icon><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile" :icon="UserFilled">個人資料</el-dropdown-item>
                <el-dropdown-item command="logout" :icon="SwitchButton" divided>
                  登出系統
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="sh-main-scroll">
        <RouterView />
      </main>
    </div>
  </div>
</template>
