<script setup lang="ts">
import { Refresh } from '@element-plus/icons-vue'
import { computed, onMounted, ref } from 'vue'

import { ApiClientError } from '@/api/client'
import { DEPARTMENT_UNIT_TYPE_META, type DepartmentUnitType } from '@/api/departments'
import { employeesApi, EMPLOYMENT_STATUS_META, type EmployeeDetail } from '@/api/employees'
import { API_STATUS } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useAsyncAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'
import { formatDate, formatDateTime } from '@/utils/date'

const authStore = useAuthStore()
const profile = ref<EmployeeDetail | null>(null)
const unbound = ref(false)

const statusLabel = computed(() =>
  profile.value ? EMPLOYMENT_STATUS_META[profile.value.employmentStatus].label : '',
)

const { loading, execute: loadProfile } = useAsyncAction(async () => {
  unbound.value = false
  try {
    profile.value = await employeesApi.getMe()
  } catch (error) {
    if (error instanceof ApiClientError && error.status === API_STATUS.NOT_FOUND) {
      profile.value = null
      unbound.value = true
      return
    }
    throw error
  }
})

onMounted(() => {
  void loadProfile()
})
</script>

<template>
  <PageContainer title="個人資料" description="檢視您的員工基本資料、所屬組織單位與管轄單位。">
    <template #actions>
      <el-button data-testid="btn-go-change-password" @click="$router.push({ name: 'change-password' })">
        修改密碼
      </el-button>
      <el-button :icon="Refresh" :loading="loading" data-testid="btn-refresh-profile" @click="loadProfile">
        重新整理
      </el-button>
    </template>

    <div v-loading="loading" class="space-y-4">
      <el-card v-if="unbound" shadow="never" data-testid="profile-unbound-empty">
        <el-empty
          description="目前登入帳號尚未綁定員工主檔，請聯繫人資或系統管理員完成綁定。"
        >
          <p class="sh-muted-text">
            登入帳號：<span class="sh-mono-code">{{ authStore.user?.username ?? '-' }}</span>
          </p>
        </el-empty>
      </el-card>

      <template v-else-if="profile">
        <el-card shadow="never" data-testid="profile-detail-card">
          <template #header>
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex items-center gap-2">
                <h2 class="text-lg font-semibold">{{ profile.fullName }}</h2>
                <StatusTag :status="profile.employmentStatus" :label="statusLabel" show-code />
              </div>
              <span class="sh-muted-text sh-mono-code">{{ profile.employeeNo }}</span>
            </div>
          </template>

          <el-descriptions :column="2" border>
            <el-descriptions-item label="員工編號">
              <span class="sh-mono-code">{{ profile.employeeNo }}</span>
            </el-descriptions-item>

            <el-descriptions-item label="登入帳號">
              <span class="sh-mono-code">{{ profile.username ?? '-' }}</span>
            </el-descriptions-item>

            <el-descriptions-item label="所屬組織">
              {{ profile.departmentName }}
              <span class="sh-muted-text sh-mono-code ml-1">({{ profile.departmentCode }})</span>
            </el-descriptions-item>

            <el-descriptions-item label="職稱">
              {{ profile.jobTitle }}
            </el-descriptions-item>

            <el-descriptions-item label="公司信箱">
              {{ profile.email }}
            </el-descriptions-item>

            <el-descriptions-item label="聯絡電話">
              {{ profile.phone ?? '-' }}
            </el-descriptions-item>

            <el-descriptions-item label="到職日期">
              {{ formatDate(profile.hireDate) }}
            </el-descriptions-item>

            <el-descriptions-item label="離職日期">
              {{ formatDate(profile.resignDate) }}
            </el-descriptions-item>

            <el-descriptions-item label="最後更新時間" :span="2">
              {{ formatDateTime(profile.updatedAt) }}
            </el-descriptions-item>
          </el-descriptions>
        </el-card>

        <el-card shadow="never" data-testid="profile-managed-departments-card">
          <template #header>
            <h3 class="text-base font-semibold">管轄組織單位</h3>
          </template>

          <el-empty
            v-if="profile.managedDepartments.length === 0"
            description="目前未擔任任何組織單位主管"
            :image-size="64"
          />

          <el-table v-else :data="profile.managedDepartments" border stripe>
            <el-table-column prop="departmentCode" label="組織代碼" width="140">
              <template #default="{ row }">
                <span class="sh-mono-code">{{ row.departmentCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="departmentName" label="組織名稱" min-width="180" />
            <el-table-column label="層級" width="120" align="center">
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="DEPARTMENT_UNIT_TYPE_META[row.unitType as DepartmentUnitType].tagType"
                >
                  {{ DEPARTMENT_UNIT_TYPE_META[row.unitType as DepartmentUnitType].label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="主管性質" width="120" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.managerType === 'PRIMARY' ? 'primary' : 'info'">
                  {{ row.managerType === 'PRIMARY' ? '正主管' : '副主管' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </template>
    </div>
  </PageContainer>
</template>
