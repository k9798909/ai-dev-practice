<script setup lang="ts">
import { Check, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { onMounted, reactive, ref } from 'vue'

import { adminApi, type PermissionItem, type RoleWithPermissions } from '@/api/admin'
import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { formatDateTime } from '@/utils/date'

const roles = ref<RoleWithPermissions[]>([])
const permissions = ref<PermissionItem[]>([])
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
})

function isChecked(roleId: number, permCode: string): boolean {
  return (draftByRoleId[roleId] ?? []).includes(permCode)
}

function isLockedPermission(roleCode: string, permCode: string): boolean {
  return roleCode === 'ADMIN' && permCode === PERMISSION_CODES.SYSTEM_ADMIN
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

function isDirty(role: RoleWithPermissions): boolean {
  const original = [...role.permissionCodes].sort().join(',')
  const draft = [...(draftByRoleId[role.id] ?? [])].sort().join(',')
  return original !== draft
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
    subtitle="維護系統既定角色之細粒度功能權限碼矩陣（儲存後將即時使持有該角色帳號之活躍 Session 失效）"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadMatrix">重新載入</el-button>
    </template>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      class="mb-4"
      title="防系統鎖死護欄：系統管理員（ADMIN）固定保留 system:admin 權限碼，不可移除；其餘角色皆可依需求自由調整權限勾選。"
    />

    <el-card shadow="never">
      <el-table
        v-loading="loading"
        :data="roles"
        border
        stripe
        class="w-full"
        data-testid="role-permission-matrix"
      >
        <el-table-column label="角色" width="210" fixed="left">
          <template #default="{ row }">
            <div class="font-semibold">{{ row.name }}</div>
            <div class="sh-muted-text sh-mono-code text-xs">{{ row.code }}</div>
            <p v-if="row.description" class="sh-muted-text mt-1 text-xs leading-snug">
              {{ row.description }}
            </p>
          </template>
        </el-table-column>

        <el-table-column
          v-for="perm in permissions"
          :key="perm.code"
          :label="perm.name"
          min-width="150"
          align="center"
        >
          <template #header>
            <div class="leading-tight">
              <div class="font-medium">{{ perm.name }}</div>
              <div class="sh-muted-text sh-mono-code text-xs font-normal">{{ perm.code }}</div>
            </div>
          </template>

          <template #default="{ row }">
            <el-tooltip
              v-if="isLockedPermission(row.code, perm.code)"
              content="ADMIN 角色必須保留 system:admin 權限以防止系統鎖死"
              placement="top"
            >
              <el-checkbox
                :model-value="true"
                disabled
                :data-testid="`perm-${row.code}-${perm.code}`"
              />
            </el-tooltip>
            <el-checkbox
              v-else
              :model-value="isChecked(row.id, perm.code)"
              :disabled="savingRoleId === row.id"
              :data-testid="`perm-${row.code}-${perm.code}`"
              @update:model-value="(val: unknown) => togglePermission(row, perm.code, Boolean(val))"
            />
          </template>
        </el-table-column>

        <el-table-column label="最後更新" width="165">
          <template #default="{ row }">
            <span class="sh-mono-code text-xs">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="120" align="center" fixed="right">
          <template #default="{ row }">
            <el-button
              type="primary"
              size="small"
              :icon="Check"
              :disabled="!isDirty(row)"
              :loading="savingRoleId === row.id"
              :data-testid="`btn-save-role-${row.code}`"
              @click="handleSaveRole(row)"
            >
              儲存
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </PageContainer>
</template>
