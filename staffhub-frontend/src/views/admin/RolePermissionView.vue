<script setup lang="ts">
import { Check, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'

import { adminApi, type PermissionItem, type RoleWithPermissions } from '@/api/admin'
import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { formatDateTime } from '@/utils/date'

interface PermissionModuleGroup {
  module: string
  label: string
  items: PermissionItem[]
}

const MODULE_LABELS: Record<string, string> = {
  employee: '員工管理',
  department: '組織架構',
  auth: '系統與帳號管理',
}

const roles = ref<RoleWithPermissions[]>([])
const permissions = ref<PermissionItem[]>([])
const selectedRoleId = ref<number | null>(null)
const permissionKeyword = ref('')
const draftByRoleId = reactive<Record<number, string[]>>({})
const savingRoleId = ref<number | null>(null)

function syncDrafts(list: RoleWithPermissions[]): void {
  for (const role of list) {
    draftByRoleId[role.id] = [...role.permissionCodes]
  }
}

const { loading, execute: loadMatrix } = useAsyncAction(async () => {
  const [roleList, permList] = await Promise.all([
    adminApi.listRoles(),
    adminApi.listPermissions(),
  ])
  roles.value = roleList
  permissions.value = permList
  syncDrafts(roleList)

  if (roleList.length > 0 && !roleList.some((r) => r.id === selectedRoleId.value)) {
    selectedRoleId.value = roleList[0]!.id
  }
})

const activeRole = computed(
  () => roles.value.find((role) => role.id === selectedRoleId.value) ?? null,
)

const filteredModuleGroups = computed<PermissionModuleGroup[]>(() => {
  const kw = permissionKeyword.value.trim().toLowerCase()
  const grouped = new Map<string, PermissionItem[]>()

  for (const perm of permissions.value) {
    const moduleLabel = MODULE_LABELS[perm.module] ?? perm.module
    if (
      kw &&
      !perm.name.toLowerCase().includes(kw) &&
      !perm.code.toLowerCase().includes(kw) &&
      !perm.module.toLowerCase().includes(kw) &&
      !moduleLabel.toLowerCase().includes(kw)
    ) {
      continue
    }
    const bucket = grouped.get(perm.module)
    if (bucket) {
      bucket.push(perm)
    } else {
      grouped.set(perm.module, [perm])
    }
  }

  return Array.from(grouped.entries()).map(([module, items]) => ({
    module,
    label: MODULE_LABELS[module] ?? module,
    items,
  }))
})

function isChecked(roleId: number, permCode: string): boolean {
  return (draftByRoleId[roleId] ?? []).includes(permCode)
}

function isLockedPermission(roleCode: string, permCode: string): boolean {
  return roleCode === 'IT_ADMIN' && permCode === PERMISSION_CODES.SYSTEM_ADMIN
}

function togglePermission(role: RoleWithPermissions, permCode: string, checked: boolean): void {
  if (isLockedPermission(role.code, permCode)) {
    return
  }
  const current = new Set(draftByRoleId[role.id] ?? [])
  if (checked) {
    current.add(permCode)
  } else {
    current.delete(permCode)
  }
  draftByRoleId[role.id] = Array.from(current)
}

function countCheckedInGroup(roleId: number, group: PermissionModuleGroup): number {
  const current = new Set(draftByRoleId[roleId] ?? [])
  return group.items.filter((item) => current.has(item.code)).length
}

function isGroupAllChecked(roleId: number, group: PermissionModuleGroup): boolean {
  return group.items.length > 0 && countCheckedInGroup(roleId, group) === group.items.length
}

function isGroupIndeterminate(roleId: number, group: PermissionModuleGroup): boolean {
  const count = countCheckedInGroup(roleId, group)
  return count > 0 && count < group.items.length
}

function toggleModuleGroup(
  role: RoleWithPermissions,
  group: PermissionModuleGroup,
  checked: boolean,
): void {
  const current = new Set(draftByRoleId[role.id] ?? [])
  for (const item of group.items) {
    if (isLockedPermission(role.code, item.code)) {
      current.add(item.code)
      continue
    }
    if (checked) {
      current.add(item.code)
    } else {
      current.delete(item.code)
    }
  }
  draftByRoleId[role.id] = Array.from(current)
}

function isDirty(role: RoleWithPermissions): boolean {
  const original = [...role.permissionCodes].sort().join(',')
  const draft = [...(draftByRoleId[role.id] ?? [])].sort().join(',')
  return original !== draft
}

function resetRoleDraft(role: RoleWithPermissions): void {
  draftByRoleId[role.id] = [...role.permissionCodes]
}

async function handleSaveRole(role: RoleWithPermissions): Promise<void> {
  savingRoleId.value = role.id
  try {
    const updated = await adminApi.updateRolePermissions(role.id, draftByRoleId[role.id] ?? [])
    const idx = roles.value.findIndex((item) => item.id === role.id)
    if (idx !== -1) {
      roles.value[idx] = updated
    }
    draftByRoleId[role.id] = [...updated.permissionCodes]
    ElMessage.success(`角色「${role.name}」權限已更新，持有該角色之帳號將需重新登入`)
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '更新角色權限失敗'
    ElMessage.error(msg)
  } finally {
    savingRoleId.value = null
  }
}

onMounted(() => {
  void loadMatrix()
})
</script>

<template>
  <PageContainer
    title="角色與權限"
    description="選擇左側角色並依功能模組維護細粒度權限碼（儲存後將即時使持有該角色帳號之活躍 Session 失效）"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadMatrix">重新載入</el-button>
    </template>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      class="mb-4"
      title="防系統鎖死護欄：資訊系統管理員（IT_ADMIN）固定保留 system:admin 權限碼，不可移除；其餘角色皆可依模組自由調整授權。"
    />

    <div v-loading="loading" class="grid grid-cols-1 gap-4 lg:grid-cols-[280px_1fr]">
      <!-- 左側角色清單 -->
      <el-card shadow="never" body-class="p-3" data-testid="role-list-panel">
        <template #header>
          <div class="flex items-center justify-between">
            <span class="font-semibold">系統角色</span>
            <span class="sh-muted-text text-xs">共 {{ roles.length }} 個</span>
          </div>
        </template>

        <div class="flex flex-col gap-2">
          <button
            v-for="role in roles"
            :key="role.id"
            type="button"
            :data-testid="`role-item-${role.code}`"
            class="flex w-full cursor-pointer flex-col gap-1 rounded-lg border px-3 py-2.5 text-left transition-colors"
            :class="
              selectedRoleId === role.id
                ? 'border-[var(--el-color-primary)] bg-[var(--el-color-primary-light-9)]'
                : 'border-[var(--el-border-color-lighter)] hover:border-[var(--el-border-color)]'
            "
            @click="selectedRoleId = role.id"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="truncate font-semibold">{{ role.name }}</span>
              <div class="flex items-center gap-1.5">
                <el-tag v-if="isDirty(role)" size="small" type="warning" effect="plain">
                  未儲存
                </el-tag>
                <el-tag size="small" type="info" effect="plain">
                  {{ (draftByRoleId[role.id] ?? []).length }} / {{ permissions.length }}
                </el-tag>
              </div>
            </div>
            <span class="sh-muted-text sh-mono-code text-xs">{{ role.code }}</span>
          </button>
        </div>
      </el-card>

      <!-- 右側依模組分組之權限勾選區 -->
      <el-card shadow="never" data-testid="role-permission-detail">
        <template v-if="activeRole" #header>
          <div class="flex flex-wrap items-center justify-between gap-3">
            <div>
              <div class="flex items-center gap-2">
                <h2 class="text-base font-semibold">{{ activeRole.name }}</h2>
                <el-tag size="small" type="info" effect="plain" class="sh-mono-code">
                  {{ activeRole.code }}
                </el-tag>
              </div>
              <p v-if="activeRole.description" class="sh-muted-text mt-1 text-xs">
                {{ activeRole.description }}
              </p>
              <p class="sh-muted-text mt-1 text-xs">
                最後更新：<span class="sh-mono-code">{{ formatDateTime(activeRole.updatedAt) }}</span>
              </p>
            </div>

            <div class="flex items-center gap-2">
              <el-button
                :icon="RefreshLeft"
                :disabled="!isDirty(activeRole) || savingRoleId === activeRole.id"
                @click="resetRoleDraft(activeRole)"
              >
                還原變更
              </el-button>
              <el-button
                type="primary"
                :icon="Check"
                :disabled="!isDirty(activeRole)"
                :loading="savingRoleId === activeRole.id"
                :data-testid="`btn-save-role-${activeRole.code}`"
                @click="handleSaveRole(activeRole)"
              >
                儲存權限
              </el-button>
            </div>
          </div>
        </template>

        <template v-if="activeRole">
          <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
            <el-input
              v-model="permissionKeyword"
              clearable
              placeholder="篩選權限名稱、權限碼或所屬模組..."
              class="max-w-sm"
              data-testid="input-permission-filter"
            >
              <template #prefix>
                <el-icon><Search /></el-icon>
              </template>
            </el-input>

            <span class="sh-muted-text text-xs">
              已勾選 {{ (draftByRoleId[activeRole.id] ?? []).length }} / {{ permissions.length }} 項權限
            </span>
          </div>

          <el-empty
            v-if="filteredModuleGroups.length === 0"
            description="查無符合條件的功能權限"
          />

          <div v-else class="flex flex-col gap-4">
            <section
              v-for="group in filteredModuleGroups"
              :key="group.module"
              :data-testid="`perm-module-${group.module}`"
              class="rounded-lg border border-[var(--el-border-color-lighter)] p-4"
            >
              <div
                class="mb-3 flex items-center justify-between border-b border-[var(--el-border-color-lighter)] pb-2.5"
              >
                <el-checkbox
                  :model-value="isGroupAllChecked(activeRole.id, group)"
                  :indeterminate="isGroupIndeterminate(activeRole.id, group)"
                  :disabled="savingRoleId === activeRole.id"
                  :data-testid="`module-check-all-${group.module}`"
                  @update:model-value="
                    (val: unknown) => toggleModuleGroup(activeRole!, group, Boolean(val))
                  "
                >
                  <span class="font-semibold">{{ group.label }}</span>
                  <span class="sh-muted-text sh-mono-code ml-1.5 text-xs">({{ group.module }})</span>
                </el-checkbox>

                <span class="sh-muted-text text-xs">
                  {{ countCheckedInGroup(activeRole.id, group) }} / {{ group.items.length }}
                </span>
              </div>

              <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div
                  v-for="perm in group.items"
                  :key="perm.code"
                  class="flex items-start justify-between rounded-md border border-[var(--el-border-color-extra-light)] px-3 py-2"
                >
                  <el-tooltip
                    v-if="isLockedPermission(activeRole.code, perm.code)"
                    content="IT_ADMIN 角色必須保留 system:admin 權限以防止系統鎖死"
                    placement="top"
                  >
                    <el-checkbox
                      :model-value="true"
                      disabled
                      :data-testid="`perm-${activeRole.code}-${perm.code}`"
                    >
                      <div class="leading-tight">
                        <div class="font-medium">{{ perm.name }}</div>
                        <div class="sh-muted-text sh-mono-code text-xs">{{ perm.code }}</div>
                      </div>
                    </el-checkbox>
                  </el-tooltip>

                  <el-checkbox
                    v-else
                    :model-value="isChecked(activeRole.id, perm.code)"
                    :disabled="savingRoleId === activeRole.id"
                    :data-testid="`perm-${activeRole.code}-${perm.code}`"
                    @update:model-value="
                      (val: unknown) => togglePermission(activeRole!, perm.code, Boolean(val))
                    "
                  >
                    <div class="leading-tight">
                      <div class="font-medium">{{ perm.name }}</div>
                      <div class="sh-muted-text sh-mono-code text-xs">{{ perm.code }}</div>
                    </div>
                  </el-checkbox>

                  <el-tag
                    v-if="isLockedPermission(activeRole.code, perm.code)"
                    size="small"
                    type="danger"
                    effect="plain"
                  >
                    必留
                  </el-tag>
                </div>
              </div>
            </section>
          </div>
        </template>

        <el-empty v-else description="請從左側選擇要編輯的角色" />
      </el-card>
    </div>
  </PageContainer>
</template>
