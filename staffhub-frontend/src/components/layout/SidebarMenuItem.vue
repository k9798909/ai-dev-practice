<script setup lang="ts">
import type { MenuTreeNode } from '@/api/menus'
import { resolveMenuIcon } from '@/constants/menuIcons'

defineProps<{
  node: MenuTreeNode
}>()
</script>

<template>
  <el-sub-menu
    v-if="node.menuType === 'DIR'"
    :index="`dir-${node.code}`"
    :data-testid="`nav-group-${node.code}`"
  >
    <template #title>
      <el-icon :size="18">
        <component :is="resolveMenuIcon(node.iconKey, true)" />
      </el-icon>
      <span>{{ node.title }}</span>
    </template>
    <SidebarMenuItem v-for="child in node.children" :key="child.id" :node="child" />
  </el-sub-menu>

  <el-menu-item
    v-else-if="node.path"
    :index="node.path"
    :data-testid="`nav-item-${node.code}`"
    :aria-label="node.title"
  >
    <el-icon :size="18">
      <component :is="resolveMenuIcon(node.iconKey, false)" />
    </el-icon>
    <template #title>
      <span>{{ node.title }}</span>
    </template>
  </el-menu-item>
</template>
