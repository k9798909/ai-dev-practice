<script setup lang="ts">
defineProps<{
  title: string
  description?: string
}>()
</script>

<template>
  <section class="sh-page-container">
    <header class="sh-page-header">
      <div>
        <h1 class="sh-page-title">{{ title }}</h1>
        <p v-if="description" class="sh-page-subtitle">{{ description }}</p>
      </div>

      <div v-if="$slots.actions" class="flex items-center gap-3">
        <slot name="actions" />
      </div>
    </header>

    <slot />
  </section>
</template>
