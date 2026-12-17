<script setup lang="ts">
import { useTitle } from '@vueuse/core'
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import { useTheme } from '@/composables/useTheme'

const route = useRoute()

// 啟動時立即同步使用者偏好的深／淺色主題至 html.dark
useTheme()

// 依目前路由 meta.title 自動同步瀏覽器分頁標題
useTitle(computed(() => route.meta.title ?? 'StaffHub 企業內部員工系統'))
</script>

<template>
  <RouterView />
</template>
