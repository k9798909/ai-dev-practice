<script setup lang="ts">
import { getActivePinia } from 'pinia'
import { computed } from 'vue'

import { useMetadataStore } from '@/stores/metadata'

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
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'CANCELLED'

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
  PENDING: { label: '待審核', type: 'warning' },
  APPROVED: { label: '已核准', type: 'success' },
  REJECTED: { label: '已退回', type: 'danger' },
  CANCELLED: { label: '已撤回', type: 'info' },
}

const props = withDefaults(
  defineProps<{
    status?: string | null
    /** 可選的字典群組代碼（如 user_status、employee_status、department_status），提供時優先讀後端 sys_params */
    group?: string
    /** 可選的自訂語意標籤（例如將員工的 ACTIVE 顯示覆寫為「在職」） */
    label?: string
    /** 是否一併顯示原始英文狀態碼（例如：啟用中（ACTIVE）） */
    showCode?: boolean
    size?: 'small' | 'default' | 'large'
  }>(),
  {
    status: null,
    group: undefined,
    label: undefined,
    showCode: false,
    size: 'default',
  },
)

const resolved = computed(() => {
  const customLabel = props.label?.trim()
  const dictLabel =
    props.group && props.status && getActivePinia()
      ? useMetadataStore().getParamLabel(props.group, props.status)
      : undefined
  const dynamicLabel = dictLabel && dictLabel !== props.status ? dictLabel : undefined

  if (!props.status) {
    return { label: customLabel || '未知狀態', type: 'info' as const }
  }

  if (!Object.hasOwn(STATUS_META, props.status)) {
    const fallbackLabel = dynamicLabel || customLabel || props.status
    return {
      label: props.showCode && (dynamicLabel || customLabel) ? `${fallbackLabel}（${props.status}）` : fallbackLabel,
      type: 'info' as const,
    }
  }

  const meta = STATUS_META[props.status as DomainStatus]
  const baseLabel = dynamicLabel || customLabel || meta.label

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
