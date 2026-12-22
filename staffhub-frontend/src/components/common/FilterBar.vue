<script setup lang="ts">
import { Refresh, Search } from '@element-plus/icons-vue'

withDefaults(
  defineProps<{
    loading?: boolean
    searchText?: string
    resetText?: string
    showResetIcon?: boolean
    searchTestId?: string
    resetTestId?: string
  }>(),
  {
    loading: false,
    searchText: '查詢',
    resetText: '重設',
    showResetIcon: false,
  },
)

const emit = defineEmits<{
  search: []
  reset: []
}>()
</script>

<template>
  <el-card shadow="never" class="sh-surface-card">
    <form class="flex flex-wrap items-center gap-3" @submit.prevent="emit('search')">
      <slot />

      <div class="flex items-center gap-2">
        <slot name="actions">
          <el-button
            type="primary"
            :icon="Search"
            :loading="loading"
            :data-testid="searchTestId"
            native-type="submit"
          >
            {{ searchText }}
          </el-button>
          <el-button
            :icon="showResetIcon ? Refresh : undefined"
            :data-testid="resetTestId"
            @click="emit('reset')"
          >
            {{ resetText }}
          </el-button>
        </slot>
      </div>
    </form>
  </el-card>
</template>
