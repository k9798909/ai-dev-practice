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
    /** 是否一併顯示原始英文狀態碼（例如：啟用中（ACTIVE）） */
    showCode?: boolean
    size?: 'small' | 'default' | 'large'
  }>(),
  {
    status: null,
    showCode: false,
    size: 'default',
  },
)

const resolved = computed(() => {
  if (!props.status) {
    return { label: '未知狀態', type: 'info' as const }
  }

  const meta = STATUS_META[props.status as DomainStatus]
  if (!meta) {
    return { label: props.status, type: 'info' as const }
  }

  return {
    type: meta.type,
    label: props.showCode ? `${meta.label}（${props.status}）` : meta.label,
  }
})
</script>

<template>
  <el-tag :type="resolved.type" :size="size" effect="light">
    {{ resolved.label }}
  </el-tag>
</template>
