<script setup lang="ts">
import { useTitle } from '@vueuse/core'
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'

const route = useRoute()

// 依目前路由 meta.title 自動同步瀏覽器分頁標題
useTitle(computed(() => route.meta.title ?? 'StaffHub 企業內部員工系統'))
</script>

<template>
  <RouterView />
</template>
