<script setup lang="ts">
import { computed } from 'vue'

/**
 * 全站業務狀態碼聯集（對齊 DATABASE.md：帳號、員工在職與部門狀態）。
 */
export type DomainStatus =
  | 'ACTIVE'
  | 'DISABLED'
  | 'LOCKED'
  | 'ON_LEAVE'
  | 'RESIGNED'
  | 'INACTIVE'

const STATUS_META: Record<
  DomainStatus,
  { label: string; type: 'success' | 'danger' | 'warning' | 'info' }
> = {
  ACTIVE: { label: '啟用中', type: 'success' },
  DISABLED: { label: '已停用', type: 'danger' },
  LOCKED: { label: '已鎖定', type: 'warning' },
  ON_LEAVE: { label: '留職停薪', type: 'warning' },
  RESIGNED: { label: '已離職', type: 'info' },
  INACTIVE: { label: '已停用', type: 'info' },
}

const props = withDefaults(
  defineProps<{
    status?: string | null
    /** 可選的自訂語意標籤（例如將員工的 ACTIVE 顯示覆寫為「在職」） */
    label?: string
    /** 是否一併顯示原始英文狀態碼（例如：啟用中（ACTIVE）） */
    showCode?: boolean
    size?: 'small' | 'default' | 'large'
  }>(),
  {
    status: null,
    label: undefined,
    showCode: false,
    size: 'default',
  },
)

const resolved = computed(() => {
  const customLabel = props.label?.trim()

  if (!props.status) {
    return { label: customLabel || '未知狀態', type: 'info' as const }
  }

  if (!Object.hasOwn(STATUS_META, props.status)) {
    const fallbackLabel = customLabel || props.status
    return {
      label: props.showCode && customLabel ? `${customLabel}（${props.status}）` : fallbackLabel,
      type: 'info' as const,
    }
  }

  const meta = STATUS_META[props.status as DomainStatus]
  const baseLabel = customLabel || meta.label

  return {
    type: meta.type,
    label: props.showCode ? `${baseLabel}（${props.status}）` : baseLabel,
  }
})
</script>

<template>
  <el-tag :type="resolved.type" :size="size" effect="light">
    {{ resolved.label }}
  </el-tag>
</template>
