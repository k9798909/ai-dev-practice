<script setup lang="ts">
import { Check, View } from '@element-plus/icons-vue'
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

import {
  NOTIFICATION_CATEGORY_LABELS,
  NOTIFICATION_LEVEL_LABELS,
  notificationsApi,
  type NotificationCategory,
  type NotificationItem,
} from '@/api/notifications'
import DataTableCard from '@/components/common/DataTableCard.vue'
import FilterBar from '@/components/common/FilterBar.vue'
import PageContainer from '@/components/common/PageContainer.vue'
import { useNotificationStore } from '@/stores/notification'
import { formatDateTime } from '@/utils/date'
import { resolveNotificationRoute } from '@/utils/notificationRoute'

const router = useRouter()
const notificationStore = useNotificationStore()

const loading = ref(false)
const markingAll = ref(false)
const items = ref<NotificationItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const unreadOnlyFilter = ref<boolean>(false)
const categoryFilter = ref<NotificationCategory | ''>('')

async function load(): Promise<void> {
  loading.value = true
  try {
    const res = await notificationsApi.list({
      page: page.value,
      pageSize: pageSize.value,
      unreadOnly: unreadOnlyFilter.value,
      category: categoryFilter.value,
    })
    items.value = res.items
    total.value = res.total
  } finally {
    loading.value = false
  }
}

async function handleSearch(): Promise<void> {
  page.value = 1
  await load()
}

async function handleReset(): Promise<void> {
  unreadOnlyFilter.value = false
  categoryFilter.value = ''
  page.value = 1
  await load()
}

async function handlePageChange(nextPage: number): Promise<void> {
  page.value = nextPage
  await load()
}

async function handleSizeChange(nextSize: number): Promise<void> {
  pageSize.value = nextSize
  page.value = 1
  await load()
}

async function handleMarkRead(item: NotificationItem): Promise<void> {
  if (item.read) {
    return
  }
  const updated = await notificationStore.markRead(item.id)
  item.read = updated.read
  item.readAt = updated.readAt
}

async function handleOpenItem(item: NotificationItem): Promise<void> {
  if (!item.read) {
    try {
      await handleMarkRead(item)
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
  if (markingAll.value) {
    return
  }
  markingAll.value = true
  try {
    await notificationStore.markAllRead()
    await load()
  } finally {
    markingAll.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <PageContainer title="站內通知" description="檢視所有待辦與系統通知，並支援篩選未讀與全部標記已讀。">
    <template #actions>
      <el-button
        data-testid="notifications-mark-all-btn"
        type="primary"
        :disabled="notificationStore.unreadCount === 0"
        :loading="markingAll"
        @click="handleMarkAllRead"
      >
        全部標記已讀
      </el-button>
    </template>

    <FilterBar @search="handleSearch" @reset="handleReset">
      <el-form-item label="狀態">
        <el-select v-model="unreadOnlyFilter" class="!w-36">
          <el-option :value="false" label="全部" />
          <el-option :value="true" label="僅未讀" />
        </el-select>
      </el-form-item>
      <el-form-item label="分類">
        <el-select v-model="categoryFilter" clearable placeholder="全部分類" class="!w-36">
          <el-option value="LEAVE" :label="NOTIFICATION_CATEGORY_LABELS.LEAVE" />
          <el-option value="SYSTEM" :label="NOTIFICATION_CATEGORY_LABELS.SYSTEM" />
        </el-select>
      </el-form-item>
    </FilterBar>

    <DataTableCard
      :total="total"
      :page="page"
      :size="pageSize"
      @update:page="handlePageChange"
      @update:size="handleSizeChange"
    >
      <el-table v-loading="loading" :data="items" border stripe empty-text="目前沒有符合條件的通知">
      <el-table-column label="狀態" width="100" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.resolvedAt" type="info" size="small">已結案</el-tag>
          <el-tag v-else-if="!row.read" :type="row.level === 'ACTION' ? 'warning' : 'primary'" size="small">
            未讀
          </el-tag>
          <el-tag v-else type="info" size="small" effect="plain">已讀</el-tag>
        </template>
      </el-table-column>

      <el-table-column label="層級" width="84" align="center">
        <template #default="{ row }">
          <el-tag :type="row.level === 'ACTION' ? 'warning' : 'info'" size="small" effect="plain">
            {{ NOTIFICATION_LEVEL_LABELS[row.level as keyof typeof NOTIFICATION_LEVEL_LABELS] ?? row.level }}
          </el-tag>
        </template>
      </el-table-column>

      <el-table-column label="分類" width="84" align="center">
        <template #default="{ row }">
          {{ NOTIFICATION_CATEGORY_LABELS[row.category as keyof typeof NOTIFICATION_CATEGORY_LABELS] ?? row.category }}
        </template>
      </el-table-column>

      <el-table-column label="通知內容" min-width="280">
        <template #default="{ row }">
          <button
            type="button"
            class="w-full cursor-pointer text-left"
            @click="handleOpenItem(row)"
          >
            <div :class="row.read ? 'font-normal sh-muted-text' : 'font-semibold'">
              {{ row.title }}
            </div>
            <div class="mt-0.5 sh-muted-text">{{ row.content }}</div>
          </button>
        </template>
      </el-table-column>

      <el-table-column label="建立時間" width="180">
        <template #default="{ row }">
          {{ formatDateTime(row.createdAt) }}
        </template>
      </el-table-column>

      <el-table-column label="操作" width="210" align="right" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="!row.read"
            type="primary"
            link
            :icon="Check"
            @click="handleMarkRead(row)"
          >
            標記已讀
          </el-button>
          <el-button
            v-if="resolveNotificationRoute(row)"
            type="primary"
            link
            :icon="View"
            @click="handleOpenItem(row)"
          >
            前往查看
          </el-button>
        </template>
      </el-table-column>
      </el-table>
    </DataTableCard>
  </PageContainer>
</template>
