<script setup lang="ts">
import { Key, Lock, Plus, Refresh, Search, Setting, Unlock } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { onMounted, ref } from 'vue'

import {
  adminApi,
  ROLE_DISPLAY_NAMES,
  USER_STATUS_META,
  type AdminUserListItem,
  type RoleWithPermissions,
} from '@/api/admin'
import type { UserStatus } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useUrlListQuery } from '@/composables/useUrlListQuery'
import { useAuthStore } from '@/stores/auth'
import { useMetadataStore } from '@/stores/metadata'
import { formatDateTime } from '@/utils/date'
import UserCreateDialog from './UserCreateDialog.vue'
import UserResetPasswordDialog from './UserResetPasswordDialog.vue'
import UserRolesDialog from './UserRolesDialog.vue'

const authStore = useAuthStore()
const metadataStore = useMetadataStore()

const { filters, page, size, syncToUrl, resetFilters } = useUrlListQuery({
  defaults: {
    keyword: '' as string | undefined,
    status: undefined as string | undefined,
    roleCode: undefined as string | undefined,
  },
})

const total = ref(0)
const rows = ref<AdminUserListItem[]>([])
const roles = ref<RoleWithPermissions[]>([])

const createDialogVisible = ref(false)
const rolesDialogVisible = ref(false)
const resetPasswordDialogVisible = ref(false)
const activeTarget = ref<AdminUserListItem | null>(null)
const statusUpdatingUserId = ref<number | null>(null)

const { loading, execute: loadUsers } = useAsyncAction(async () => {
  const res = await adminApi.listUsers({
    keyword: filters.keyword?.trim() || undefined,
    status: (filters.status || undefined) as UserStatus | undefined,
    roleCode: filters.roleCode || undefined,
    page: page.value,
    size: size.value,
  })
  rows.value = res.items
  total.value = res.total
})

async function loadRoles(): Promise<void> {
  try {
    roles.value = await adminApi.listRoles()
  } catch {
    roles.value = []
  }
}

function isTempLocked(row: AdminUserListItem): boolean {
  if (!row.lockedUntil) {
    return false
  }
  return new Date(row.lockedUntil).getTime() > Date.now()
}

async function handleUnlockTempLock(row: AdminUserListItem): Promise<void> {
  statusUpdatingUserId.value = row.id
  try {
    await adminApi.unlockUser(row.id)
    ElMessage.success(`帳號「${row.username}」已解除暫時鎖定`)
    await loadUsers()
  } finally {
    statusUpdatingUserId.value = null
  }
}

function handleSearch(): void {
  page.value = 1
  void syncToUrl()
  void loadUsers()
}

function handleReset(): void {
  void resetFilters()
  void loadUsers()
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage
  void syncToUrl()
  void loadUsers()
}

function handleSizeChange(nextSize: number): void {
  size.value = nextSize
  page.value = 1
  void syncToUrl()
  void loadUsers()
}

function openCreateDialog(): void {
  createDialogVisible.value = true
}

function openRolesDialog(row: AdminUserListItem): void {
  activeTarget.value = row
  rolesDialogVisible.value = true
}

function openResetPasswordDialog(row: AdminUserListItem): void {
  activeTarget.value = row
  resetPasswordDialogVisible.value = true
}

function isSelfAccount(row: AdminUserListItem): boolean {
  return authStore.user?.id === row.id
}

async function handleChangeStatus(row: AdminUserListItem, nextStatus: UserStatus): Promise<void> {
  const actionLabel =
    nextStatus === 'ACTIVE'
      ? row.status === 'LOCKED'
        ? '解鎖並啟用'
        : '重新啟用'
      : nextStatus === 'DISABLED'
        ? '停用'
        : '鎖定'

  const sessionNote =
    nextStatus === 'ACTIVE' ? '' : '，且會立即強制登出該帳號所有活躍 Session'

  try {
    await ElMessageBox.confirm(
      `確定要將帳號「${row.username}」${actionLabel}嗎？此操作將立即生效${sessionNote}。`,
      `${actionLabel}帳號確認`,
      {
        confirmButtonText: `確認${actionLabel}`,
        cancelButtonText: '取消',
        type: nextStatus === 'ACTIVE' ? 'info' : 'warning',
      },
    )
  } catch {
    return
  }

  statusUpdatingUserId.value = row.id
  try {
    await adminApi.updateUserStatus(row.id, {
      status: nextStatus,
      version: row.version,
    })
    ElMessage.success(`帳號「${row.username}」已${actionLabel}`)
    await loadUsers()
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : '變更帳號狀態失敗'
    ElMessage.error(msg)
  } finally {
    statusUpdatingUserId.value = null
  }
}

function handleUserCreated(): void {
  ElMessage.success('系統帳號開通成功')
  void loadUsers()
}

function handleUserRolesSaved(): void {
  ElMessage.success('帳號角色已更新，並已通知該帳號重新登入')
  void loadUsers()
}

function handlePasswordReset(): void {
  ElMessage.success('帳號密碼已重設，原有登入 Session 已立即失效')
  void loadUsers()
}

onMounted(() => {
  void loadRoles()
  void loadUsers()
  void metadataStore.fetchParamGroups(['user_status']).catch(() => {})
})
</script>

<template>
  <PageContainer
    title="帳號管理"
    subtitle="開通系統登入帳號、管理啟停與鎖定狀態、指派 RBAC 角色及重設密碼"
  >
    <template #actions>
      <el-button
        type="primary"
        :icon="Plus"
        data-testid="btn-open-create-user"
        @click="openCreateDialog"
      >
        開通帳號
      </el-button>
    </template>

    <el-card shadow="never" class="mb-4">
      <div class="flex flex-wrap items-center gap-3">
        <el-input
          v-model="filters.keyword"
          placeholder="搜尋登入帳號、員編或員工姓名"
          clearable
          class="w-64"
          data-testid="input-user-keyword"
          @keyup.enter="handleSearch"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>

        <el-select
          v-model="filters.status"
          clearable
          placeholder="帳號狀態"
          class="w-36"
          data-testid="select-user-status"
          @change="handleSearch"
        >
          <el-option label="啟用中" value="ACTIVE" />
          <el-option label="已停用" value="DISABLED" />
          <el-option label="已鎖定" value="LOCKED" />
        </el-select>

        <el-select
          v-model="filters.roleCode"
          clearable
          placeholder="角色篩選"
          class="w-40"
          data-testid="select-user-role"
          @change="handleSearch"
        >
          <el-option
            v-for="role in roles"
            :key="role.code"
            :label="`${role.name} (${role.code})`"
            :value="role.code"
          />
        </el-select>

        <el-button type="primary" :icon="Search" data-testid="btn-search-users" @click="handleSearch">
          查詢
        </el-button>
        <el-button :icon="Refresh" @click="handleReset">重設</el-button>
      </div>
    </el-card>

    <el-card shadow="never">
      <el-table
        v-loading="loading"
        :data="rows"
        stripe
        border
        class="w-full"
        data-testid="admin-users-table"
      >
        <el-table-column prop="username" label="登入帳號" min-width="150">
          <template #default="{ row }">
            <div class="flex items-center gap-2">
              <span class="sh-mono-code font-semibold">{{ row.username }}</span>
              <el-tag v-if="isSelfAccount(row)" size="small" type="info" effect="plain">
                目前帳號
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="狀態" width="108" align="center">
          <template #default="{ row }">
            <StatusTag
              group="user_status"
              :status="row.status"
              :label="USER_STATUS_META[row.status as UserStatus]?.label ?? row.status"
              :type="USER_STATUS_META[row.status as UserStatus]?.tagType ?? 'info'"
            />
          </template>
        </el-table-column>

        <el-table-column label="持有角色" min-width="190">
          <template #default="{ row }">
            <div class="flex flex-wrap gap-1.5">
              <el-tag
                v-for="code in row.roles"
                :key="code"
                size="small"
                :type="code === 'IT_ADMIN' ? 'danger' : 'primary'"
                effect="plain"
              >
                {{ ROLE_DISPLAY_NAMES[code] ?? code }}
              </el-tag>
              <span v-if="!row.roles.length" class="sh-muted-text text-sm">-</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="關聯員工" min-width="190">
          <template #default="{ row }">
            <template v-if="row.employee">
              <div class="font-medium">{{ row.employee.fullName }}</div>
              <div class="sh-muted-text sh-mono-code text-xs">
                {{ row.employee.employeeNo
                }}{{ row.employee.departmentName ? ` · ${row.employee.departmentName}` : '' }}
              </div>
            </template>
            <span v-else class="sh-muted-text text-sm">未綁定</span>
          </template>
        </el-table-column>

        <el-table-column label="最後登入時間" width="175">
          <template #default="{ row }">
            <span class="sh-mono-code text-sm">{{ formatDateTime(row.lastLoginAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <div class="flex flex-wrap items-center gap-1">
              <el-button
                link
                type="primary"
                size="small"
                :icon="Setting"
                :data-testid="`btn-user-roles-${row.id}`"
                @click="openRolesDialog(row)"
              >
                角色
              </el-button>
              <el-button
                link
                type="primary"
                size="small"
                :icon="Key"
                :data-testid="`btn-user-password-${row.id}`"
                @click="openResetPasswordDialog(row)"
              >
                重設密碼
              </el-button>

              <template v-if="row.status === 'ACTIVE'">
                <el-button
                  v-if="isTempLocked(row)"
                  link
                  type="success"
                  size="small"
                  :icon="Unlock"
                  :loading="statusUpdatingUserId === row.id"
                  :data-testid="`btn-user-unlock-temp-${row.id}`"
                  @click="handleUnlockTempLock(row)"
                >
                  解除暫鎖
                </el-button>
                <el-button
                  link
                  type="warning"
                  size="small"
                  :icon="Lock"
                  :disabled="isSelfAccount(row)"
                  :loading="statusUpdatingUserId === row.id"
                  :data-testid="`btn-user-disable-${row.id}`"
                  @click="handleChangeStatus(row, 'DISABLED')"
                >
                  停用
                </el-button>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :disabled="isSelfAccount(row)"
                  :loading="statusUpdatingUserId === row.id"
                  :data-testid="`btn-user-lock-${row.id}`"
                  @click="handleChangeStatus(row, 'LOCKED')"
                >
                  鎖定
                </el-button>
              </template>
              <el-button
                v-else
                link
                type="success"
                size="small"
                :icon="Unlock"
                :loading="statusUpdatingUserId === row.id"
                :data-testid="`btn-user-enable-${row.id}`"
                @click="handleChangeStatus(row, 'ACTIVE')"
              >
                {{ row.status === 'LOCKED' ? '解鎖' : '啟用' }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="mt-4 flex justify-end">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <UserCreateDialog
      v-model="createDialogVisible"
      :roles="roles"
      @saved="handleUserCreated"
    />

    <UserRolesDialog
      v-model="rolesDialogVisible"
      :user="activeTarget"
      :roles="roles"
      @saved="handleUserRolesSaved"
    />

    <UserResetPasswordDialog
      v-model="resetPasswordDialogVisible"
      :user="activeTarget"
      @saved="handlePasswordReset"
    />
  </PageContainer>
</template>
