<script setup lang="ts">
withDefaults(
  defineProps<{
    modelValue: boolean
    title: string
    width?: string
    loading?: boolean
    confirmText?: string
    confirmType?: 'primary' | 'success' | 'warning' | 'danger'
    cancelText?: string
    confirmDisabled?: boolean
    confirmTestId?: string
    closeOnClickModal?: boolean
  }>(),
  {
    width: '540px',
    loading: false,
    confirmText: '儲存',
    confirmType: 'primary',
    cancelText: '取消',
    confirmDisabled: false,
    closeOnClickModal: false,
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  confirm: []
  cancel: []
  open: []
  closed: []
}>()

function handleCancel(): void {
  emit('update:modelValue', false)
  emit('cancel')
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    :width="width"
    :close-on-click-modal="closeOnClickModal"
    destroy-on-close
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
    @open="emit('open')"
    @closed="emit('closed')"
  >
    <slot />

    <template #footer>
      <slot name="footer">
        <el-button :disabled="loading" @click="handleCancel">{{ cancelText }}</el-button>
        <el-button
          :type="confirmType"
          :loading="loading"
          :disabled="confirmDisabled"
          :data-testid="confirmTestId"
          @click="emit('confirm')"
        >
          {{ confirmText }}
        </el-button>
      </slot>
    </template>
  </el-dialog>
</template>
