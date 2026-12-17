<script setup lang="ts">
import { Moon, Sunny } from '@element-plus/icons-vue'

import { useTheme } from '@/composables/useTheme'

const { isDark, toggleDark, themeLabel } = useTheme()
</script>

<template>
  <el-tooltip :content="themeLabel" placement="bottom">
    <el-button
      data-testid="theme-toggle-btn"
      :icon="isDark ? Sunny : Moon"
      circle
      plain
      :aria-label="themeLabel"
      @click="toggleDark()"
    />
  </el-tooltip>
</template>
