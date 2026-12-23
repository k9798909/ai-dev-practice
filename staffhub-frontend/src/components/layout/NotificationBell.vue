<script setup lang="ts">
import { Bell } from '@element-plus/icons-vue'
import { ref } from 'vue'
import { useRouter } from 'vue-router'

import type { NotificationItem } from '@/api/notifications'
import { useNotificationStore } from '@/stores/notification'
import { formatDateTime } from '@/utils/date'
import { resolveNotificationRoute } from '@/utils/notificationRoute'

const router = useRouter()
const notificationStore = useNotificationStore()
const popoverVisible = ref(false)
const markingAll = ref(false)

async function handleItemClick(item: NotificationItem): Promise<void> {
  popoverVisible.value = false
  if (!item.read) {
    try {
      await notificationStore.markRead(item.id)
    } catch {
      // 錯誤已由 Axios 全域攔截器提示
    }
  }
  const target = resolveNotificationRoute(item)
  if (target) {
    void router.push(target)
  }
}

async function handleMarkAllRead(): Promise<void> {
  if (markingAll.value || notificationStore.unreadCount === 0) {
    return
  }
  markingAll.value = true
  try {
    await notificationStore.markAllRead()
  } catch {
    // 錯誤已由 Axios 全域攔截器提示
  } finally {
    markingAll.value = false
  }
}

function goAllNotifications(): void {
  popoverVisible.value = false
  void router.push('/notifications')
}
</script>

<template>
  <el-popover
    v-model:visible="popoverVisible"
    placement="bottom-end"
    :width="340"
    trigger="click"
  >
    <template #reference>
      <el-button
        data-testid="topbar-notification-btn"
        text
        circle
        aria-label="站內通知"
      >
        <el-badge
          :value="notificationStore.unreadCount"
          :max="99"
          :hidden="notificationStore.unreadCount <= 0"
          data-testid="topbar-notification-badge"
        >
          <el-icon :size="18"><Bell /></el-icon>
        </el-badge>
      </el-button>
    </template>

    <div class="flex flex-col">
      <div class="flex items-center justify-between border-b border-[var(--el-border-color-lighter)] pb-2">
        <span class="text-sm font-semibold">站內通知</span>
        <el-button
          v-if="notificationStore.unreadCount > 0"
          data-testid="popover-mark-all-read-btn"
          type="primary"
          link
          size="small"
          :loading="markingAll"
          @click="handleMarkAllRead"
        >
          全部標記已讀
        </el-button>
      </div>

      <div v-if="notificationStore.recentItems.length === 0" class="py-6 text-center text-sm sh-muted-text">
        目前沒有通知
      </div>

      <ul v-else class="divide-y divide-[var(--el-border-color-lighter)]">
        <li
          v-for="item in notificationStore.recentItems"
          :key="item.id"
          :data-testid="`popover-notification-item-${item.id}`"
          class="cursor-pointer rounded px-2 py-2.5 transition-colors hover:bg-[var(--el-fill-color-light)]"
          @click="handleItemClick(item)"
        >
          <div class="flex items-start justify-between gap-2">
            <div class="flex min-w-0 items-center gap-1.5">
              <span
                v-if="!item.read"
                class="inline-block h-2 w-2 shrink-0 rounded-full"
                :class="item.level === 'ACTION' ? 'bg-[var(--el-color-warning)]' : 'bg-[var(--el-color-primary)]'"
              />
              <span class="truncate text-sm" :class="item.read ? 'font-normal sh-muted-text' : 'font-semibold'">
                {{ item.title }}
              </span>
            </div>
            <el-tag
              size="small"
              :type="item.resolvedAt ? 'info' : item.level === 'ACTION' ? 'warning' : 'primary'"
              effect="plain"
            >
              {{ item.resolvedAt ? '已結案' : item.level === 'ACTION' ? '待辦' : '通知' }}
            </el-tag>
          </div>
          <p class="mt-1 line-clamp-2 text-xs sh-muted-text">{{ item.content }}</p>
          <p class="mt-1 text-xs sh-muted-text">{{ formatDateTime(item.createdAt) }}</p>
        </li>
      </ul>

      <div class="mt-2 border-t border-[var(--el-border-color-lighter)] pt-2 text-center">
        <el-button
          data-testid="popover-view-all-btn"
          type="primary"
          link
          size="small"
          @click="goAllNotifications"
        >
          查看全部通知
        </el-button>
      </div>
    </div>
  </el-popover>
</template>
