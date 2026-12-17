<script setup lang="ts">
import { computed } from 'vue'

import { useAuthStore } from '@/stores/auth'

/**
 * 語意化功能權限顯示容器（僅供前端 UX 顯示控制，實際權限與防 IDOR 一律由後端強制驗證）。
 */
const props = defineProps<{
  /** 單一必備權限碼 */
  code?: string
  /** 任一符合即顯示的權限碼清單 */
  anyOf?: readonly string[]
}>()

const authStore = useAuthStore()

const isAllowed = computed(() => {
  if (props.code) {
    return authStore.hasPermission(props.code)
  }
  if (props.anyOf && props.anyOf.length > 0) {
    return props.anyOf.some((item) => authStore.hasPermission(item))
  }
  return true
})
</script>

<template>
  <slot v-if="isAllowed" />
  <slot v-else name="fallback" />
</template>
