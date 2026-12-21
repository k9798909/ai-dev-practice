import { defineStore } from 'pinia'
import { ref } from 'vue'

import { menusApi, type MenuTreeNode } from '@/api/menus'

/**
 * 依目前路由路徑從選單樹遞迴搜尋完整麵包屑節點路徑（如 [人事管理, 員工管理]）。
 */
export function findMenuTrailByPath(nodes: MenuTreeNode[], targetPath: string): MenuTreeNode[] {
  const normalizedTarget = targetPath === '/' ? '/' : targetPath.replace(/\/+$/, '')

  for (const node of nodes) {
    if (node.menuType === 'MENU' && node.path) {
      const normalizedNode = node.path === '/' ? '/' : node.path.replace(/\/+$/, '')
      if (normalizedNode === normalizedTarget) {
        return [node]
      }
      if (normalizedNode !== '/' && normalizedTarget.startsWith(`${normalizedNode}/`)) {
        return [node]
      }
    }
    if (node.children.length > 0) {
      const childTrail = findMenuTrailByPath(node.children, targetPath)
      if (childTrail.length > 0) {
        return [node, ...childTrail]
      }
    }
  }
  return []
}

/**
 * 全域動態選單樹狀態管理 Store（對應 Spec-006）。
 * 登入後向後端載入權限過濾後的選單樹；管理員修改選單後可強制重刷即時反映於側邊欄。
 */
export const useMenuStore = defineStore('menu', () => {
  const tree = ref<MenuTreeNode[]>([])
  const loaded = ref(false)
  const loading = ref(false)

  let inFlightFetch: Promise<MenuTreeNode[]> | null = null

  /**
   * 載入或強制重刷目前登入者的動態選單樹。
   */
  async function fetchMenus(force = false): Promise<MenuTreeNode[]> {
    if (loaded.value && !force) {
      return tree.value
    }
    if (inFlightFetch && !force) {
      return inFlightFetch
    }

    inFlightFetch = (async () => {
      loading.value = true
      try {
        const result = await menusApi.fetchMyMenus()
        tree.value = result
        loaded.value = true
        return result
      } finally {
        loading.value = false
        inFlightFetch = null
      }
    })()

    return inFlightFetch
  }

  /**
   * 依目前路由路徑取得麵包屑標題陣列（若找不到對應節點則回傳空陣列）。
   */
  function getBreadcrumbTitles(path: string): string[] {
    return findMenuTrailByPath(tree.value, path).map((node) => node.title)
  }

  /**
   * 清空選單快取（登出或 401 失效時呼叫）。
   */
  function reset(): void {
    tree.value = []
    loaded.value = false
    loading.value = false
    inFlightFetch = null
  }

  return {
    tree,
    loaded,
    loading,
    fetchMenus,
    getBreadcrumbTitles,
    reset,
  }
})
