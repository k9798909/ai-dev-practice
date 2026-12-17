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
  const hasCodeProp = props.code !== undefined
  const hasAnyOfProp = props.anyOf !== undefined

  // Fail-Closed：未傳任何權限條件、傳入空字串或空陣列時一律預設拒絕
  if (!hasCodeProp && !hasAnyOfProp) {
    return false
  }

  if (hasCodeProp) {
    const normalizedCode = props.code!.trim()
    if (!normalizedCode || !authStore.hasPermission(normalizedCode)) {
      return false
    }
  }

  if (hasAnyOfProp) {
    if (
      props.anyOf!.length === 0 ||
      !props.anyOf!.some((item) => {
        const trimmed = item.trim()
        return Boolean(trimmed) && authStore.hasPermission(trimmed)
      })
    ) {
      return false
    }
  }

  return true
})
</script>

<template>
  <slot v-if="isAllowed" />
  <slot v-else name="fallback" />
</template>
