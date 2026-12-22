<script setup lang="ts">
withDefaults(
  defineProps<{
    total: number
    page: number
    size: number
    pageSizes?: number[]
    showPagination?: boolean
  }>(),
  {
    pageSizes: () => [10, 20, 50, 100],
    showPagination: true,
  },
)

const emit = defineEmits<{
  'update:page': [value: number]
  'update:size': [value: number]
  'page-change': [value: number]
  'size-change': [value: number]
}>()

function handleCurrentChange(nextPage: number): void {
  emit('update:page', nextPage)
  emit('page-change', nextPage)
}

function handleSizeChange(nextSize: number): void {
  emit('update:size', nextSize)
  emit('size-change', nextSize)
}
</script>

<template>
  <el-card shadow="never" class="sh-surface-card">
    <slot />

    <div v-if="showPagination" class="mt-4 flex justify-end">
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next"
        @update:current-page="handleCurrentChange"
        @update:page-size="handleSizeChange"
      />
    </div>
  </el-card>
</template>
