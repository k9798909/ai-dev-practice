<script setup lang="ts">
import { Refresh } from '@element-plus/icons-vue'
import { computed, onMounted, ref } from 'vue'

import {
  LEAVE_BALANCE_CHANGE_LABELS,
  leavesApi,
  type LeaveBalanceChangeType,
  type LeaveBalanceItem,
  type LeaveBalanceLogItem,
} from '@/api/leaves'
import PageContainer from '@/components/common/PageContainer.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useMetadataStore } from '@/stores/metadata'

const metadataStore = useMetadataStore()

const currentYear = new Date().getFullYear()
const selectedYear = ref<number>(currentYear)
const yearOptions = computed(() => [currentYear - 1, currentYear, currentYear + 1])

const loadingBalances = ref(false)
const balances = ref<LeaveBalanceItem[]>([])

const loadingLogs = ref(false)
const logs = ref<LeaveBalanceLogItem[]>([])
const logPage = ref(1)
const logSize = ref(10)
const logTotal = ref(0)

function formatDateTime(val: string | null): string {
  return val ? val.replace('T', ' ').slice(0, 19) : '-'
}

function getChangeTagType(type: LeaveBalanceChangeType): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
  switch (type) {
    case 'GRANT':
      return 'success'
    case 'ADJUST':
      return 'primary'
    case 'RESERVE':
      return 'warning'
    case 'COMMIT':
      return 'danger'
    case 'RELEASE':
      return 'info'
  }
}

async function fetchBalances(): Promise<void> {
  loadingBalances.value = true
  try {
    balances.value = await leavesApi.listMyBalances(selectedYear.value)
  } finally {
    loadingBalances.value = false
  }
}

async function fetchLogs(): Promise<void> {
  loadingLogs.value = true
  try {
    const res = await leavesApi.listMyBalanceLogs({
      year: selectedYear.value,
      page: logPage.value,
      size: logSize.value,
    })
    logs.value = res.items
    logTotal.value = res.total
  } finally {
    loadingLogs.value = false
  }
}

function handleYearChange(): void {
  logPage.value = 1
  void Promise.all([fetchBalances(), fetchLogs()])
}

function handleLogPageChange(page: number): void {
  logPage.value = page
  void fetchLogs()
}

onMounted(async () => {
  await metadataStore.fetchParamGroups(['leave_type'])
  await Promise.all([fetchBalances(), fetchLogs()])
})
</script>

<template>
  <PageContainer title="我的假別額度" description="檢視各年度假別核給、已核准使用、待審核預佔與剩餘可用天數">
    <template #actions>
      <el-select v-model="selectedYear" class="w-32" @change="handleYearChange">
        <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="y" />
      </el-select>
      <el-button :icon="Refresh" @click="handleYearChange">重新整理</el-button>
    </template>

    <div class="space-y-6">
      <div v-loading="loadingBalances">
        <el-empty
          v-if="!loadingBalances && balances.length === 0"
          :description="`${selectedYear} 年度尚未設定假別額度`"
          class="sh-surface-card rounded-lg py-8"
        />
        <div v-else class="grid grid-cols-1 gap-4 md:grid-cols-3">
          <el-card v-for="item in balances" :key="item.id" shadow="never" class="sh-surface-card">
            <div class="mb-3 flex items-center justify-between">
              <StatusTag group="leave_type" :value="item.leaveType" />
              <span class="text-xs text-slate-500">{{ item.year }} 年</span>
            </div>
            <div class="mb-3 flex items-baseline gap-2">
              <span class="text-3xl font-semibold text-slate-900">{{ item.remainingDays }}</span>
              <span class="text-sm text-slate-500">天剩餘可用</span>
            </div>
            <div class="grid grid-cols-3 gap-2 border-t border-slate-100 pt-3 text-xs text-slate-600">
              <div>
                <div class="text-slate-400">核給</div>
                <div class="font-medium">{{ item.entitledDays }} 天</div>
              </div>
              <div>
                <div class="text-slate-400">已核准</div>
                <div class="font-medium">{{ item.usedDays }} 天</div>
              </div>
              <div>
                <div class="text-slate-400">待審中</div>
                <div class="font-medium text-amber-600">{{ item.pendingDays }} 天</div>
              </div>
            </div>
          </el-card>
        </div>
      </div>

      <el-card shadow="never" class="sh-surface-card">
        <template #header>
          <span class="font-medium">額度異動流水</span>
        </template>

        <el-table v-loading="loadingLogs" :data="logs" stripe empty-text="尚無額度異動紀錄">
          <el-table-column prop="createdAt" label="時間" width="170">
            <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="假別" width="110">
            <template #default="{ row }">
              <StatusTag group="leave_type" :value="row.leaveType" />
            </template>
          </el-table-column>
          <el-table-column label="異動類型" width="110">
            <template #default="{ row }">
              <el-tag :type="getChangeTagType(row.changeType)" size="small">
                {{ LEAVE_BALANCE_CHANGE_LABELS[row.changeType as LeaveBalanceChangeType] ?? row.changeType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="deltaDays" label="異動天數" width="100" align="right">
            <template #default="{ row }">{{ row.deltaDays }} 天</template>
          </el-table-column>
          <el-table-column label="異動後（核給/已用/預佔）" width="200" align="center">
            <template #default="{ row }">
              {{ row.entitledAfter }} / {{ row.usedAfter }} / {{ row.pendingAfter }}
            </template>
          </el-table-column>
          <el-table-column prop="reason" label="原因／單號" min-width="200" show-overflow-tooltip />
          <el-table-column prop="createdByName" label="操作者" width="120">
            <template #default="{ row }">{{ row.createdByName || '-' }}</template>
          </el-table-column>
        </el-table>

        <div v-if="logTotal > 0" class="mt-4 flex justify-end">
          <el-pagination
            :current-page="logPage"
            :page-size="logSize"
            :total="logTotal"
            layout="total, prev, pager, next"
            @current-change="handleLogPageChange"
          />
        </div>
      </el-card>
    </div>
  </PageContainer>
</template>
