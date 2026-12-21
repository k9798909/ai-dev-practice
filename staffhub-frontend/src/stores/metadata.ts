import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

import {
  paramsApi,
  type ParamOption,
  type PermissionMetadataItem,
  type RoleMetadataItem,
} from '@/api/params'

/**
 * 系統字典與角色／權限 Metadata 快取 Store（對應 Spec-005）。
 * 登入後按需向後端同步最新中文顯示名稱與參數選項，避免前端硬編碼過時文案。
 */
export const useMetadataStore = defineStore('metadata', () => {
  const roles = ref<RoleMetadataItem[]>([])
  const permissions = ref<PermissionMetadataItem[]>([])
  const authMetadataLoaded = ref(false)
  const paramGroups = ref<Record<string, ParamOption[]>>({})

  let inFlightAuthMetadata: Promise<void> | null = null

  const roleMap = computed<Record<string, RoleMetadataItem>>(() => {
    const map: Record<string, RoleMetadataItem> = {}
    for (const item of roles.value) {
      map[item.code] = item
    }
    return map
  })

  const permissionMap = computed<Record<string, PermissionMetadataItem>>(() => {
    const map: Record<string, PermissionMetadataItem> = {}
    for (const item of permissions.value) {
      map[item.code] = item
    }
    return map
  })

  /**
   * 載入或強制重新載入角色／權限中文 Metadata。
   */
  async function fetchAuthMetadata(force = false): Promise<void> {
    if (authMetadataLoaded.value && !force) {
      return
    }
    if (inFlightAuthMetadata && !force) {
      return inFlightAuthMetadata
    }

    inFlightAuthMetadata = (async () => {
      try {
        const data = await paramsApi.fetchAuthMetadata()
        roles.value = data.roles
        permissions.value = data.permissions
        authMetadataLoaded.value = true
      } finally {
        inFlightAuthMetadata = null
      }
    })()

    return inFlightAuthMetadata
  }

  /**
   * 按需載入並快取指定群組代碼的啟用中參數字典。
   */
  async function fetchParamGroups(groups: string[], force = false): Promise<void> {
    const targets = groups.filter((group) => force || !(group in paramGroups.value))
    if (targets.length === 0) {
      return
    }
    const fetched = await paramsApi.fetchParamOptions(targets)
    paramGroups.value = {
      ...paramGroups.value,
      ...fetched,
    }
  }

  /**
   * 取得角色中文顯示名稱（找不到時 fallback 為角色代碼本身）。
   */
  function getRoleLabel(code: string): string {
    const name = roleMap.value[code]?.name
    return name ? `${code}（${name}）` : code
  }

  /**
   * 取得指定群組的字典選項清單。
   */
  function getOptions(groupCode: string): ParamOption[] {
    return paramGroups.value[groupCode] ?? []
  }

  /**
   * 依群組與鍵值取得中文標籤（找不到時 fallback 為鍵值本身）。
   */
  function getParamLabel(groupCode: string, paramKey: string): string {
    const match = getOptions(groupCode).find((item) => item.key === paramKey)
    return match?.label ?? paramKey
  }

  /**
   * 清空本地快取（例如登出時呼叫）。
   */
  function reset(): void {
    roles.value = []
    permissions.value = []
    authMetadataLoaded.value = false
    paramGroups.value = {}
  }

  return {
    roles,
    permissions,
    authMetadataLoaded,
    paramGroups,
    roleMap,
    permissionMap,
    fetchAuthMetadata,
    fetchParamGroups,
    getRoleLabel,
    getOptions,
    getParamLabel,
    reset,
  }
})
