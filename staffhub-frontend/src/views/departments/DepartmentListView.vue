<script setup lang="ts">
import { Edit, Plus, Refresh, Search } from '@element-plus/icons-vue'
import type { ElTree } from 'element-plus'
import { computed, nextTick, onMounted, ref, watch } from 'vue'

import {
  DEPARTMENT_UNIT_TYPE_META,
  departmentsApi,
  type DepartmentDetail,
  type DepartmentManagerItem,
  type DepartmentNode,
  type DepartmentUnitType,
  type ManagerType,
} from '@/api/departments'
import { employeesApi, type EmployeeListItem } from '@/api/employees'
import { PERMISSION_CODES } from '@/api/types'
import PageContainer from '@/components/common/PageContainer.vue'
import PermissionGuard from '@/components/common/PermissionGuard.vue'
import StatusTag from '@/components/common/StatusTag.vue'
import { useConfirmAction } from '@/composables/useConfirmAction'
import { useAsyncAction, useFormAction } from '@/composables/useFormAction'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/date'
import DepartmentFormDialog from './DepartmentFormDialog.vue'

const authStore = useAuthStore()

const treeRef = ref<InstanceType<typeof ElTree>>()
const treeData = ref<DepartmentNode[]>([])
const filterKeyword = ref('')
const includeInactive = ref(false)
const selectedDepartmentId = ref<number | null>(null)
const selectedDetail = ref<DepartmentDetail | null>(null)
const managers = ref<DepartmentManagerItem[]>([])
const loadingManagers = ref(false)
const managerDialogVisible = ref(false)
const assignEmployeeId = ref<number | undefined>(undefined)
const assignManagerType = ref<ManagerType>('PRIMARY')
const candidateEmployees = ref<EmployeeListItem[]>([])
const loadingCandidates = ref(false)

// 共用新增／編輯彈窗狀態
const formDialogVisible = ref(false)
const formDialogMode = ref<'create' | 'edit'>('create')
const formInitialUnitType = ref<DepartmentUnitType>('COMPANY')
const formInitialParentId = ref<number | null>(null)

const canManageDepartments = computed(() =>
  authStore.hasPermission(PERMISSION_CODES.DEPARTMENT_MANAGE),
)

const canViewInactiveDepartments = computed(
  () =>
    authStore.hasPermission(PERMISSION_CODES.DEPARTMENT_READ) ||
    authStore.hasPermission(PERMISSION_CODES.DEPARTMENT_MANAGE),
)

const canQueryEmployees = computed(
  () =>
    authStore.hasPermission(PERMISSION_CODES.EMPLOYEE_READ) ||
    authStore.hasPermission(PERMISSION_CODES.EMPLOYEE_DEPT),
)

const selectedChildMeta = computed(() => {
  if (!selectedDetail.value) {
    return null
  }
  const meta = DEPARTMENT_UNIT_TYPE_META[selectedDetail.value.unitType]
  if (!meta.childType || !meta.childLabel) {
    return null
  }
  return {
    unitType: meta.childType,
    label: meta.childLabel,
  }
})

function findNodeInTree(nodes: DepartmentNode[], id: number): DepartmentNode | null {
  for (const node of nodes) {
    if (node.id === id) {
      return node
    }
    const found = findNodeInTree(node.children, id)
    if (found) {
      return found
    }
  }
  return null
}

const { loading: loadingDetail, execute: loadDepartmentDetail } = useAsyncAction(
  async (id: number) => {
    const detail = await departmentsApi.getDepartmentById(id)
    selectedDetail.value = detail
    await loadDepartmentManagers(id)
    return detail
  },
)

async function loadDepartmentManagers(departmentId: number): Promise<void> {
  loadingManagers.value = true
  try {
    managers.value = await departmentsApi.listDepartmentManagers(departmentId)
  } finally {
    loadingManagers.value = false
  }
}

async function openAssignManagerDialog(): Promise<void> {
  if (!selectedDetail.value) {
    return
  }
  resetAssignErrors()
  assignEmployeeId.value = undefined
  assignManagerType.value = 'PRIMARY'
  managerDialogVisible.value = true
  if (canQueryEmployees.value) {
    loadingCandidates.value = true
    try {
      const page = await employeesApi.listEmployees({ size: 100 })
      candidateEmployees.value = page.items.filter((e) => e.employmentStatus !== 'RESIGNED')
    } finally {
      loadingCandidates.value = false
    }
  }
}

const {
  loading: assigningManager,
  errorMessage: assignErrorMessage,
  reset: resetAssignErrors,
  execute: submitAssignManager,
} = useFormAction(async () => {
  if (!selectedDetail.value || !assignEmployeeId.value) {
    return
  }
  await departmentsApi.assignDepartmentManager(selectedDetail.value.id, {
    employeeId: assignEmployeeId.value,
    managerType: assignManagerType.value,
  })
  managerDialogVisible.value = false
  await loadDepartmentManagers(selectedDetail.value.id)
})

const { loading: removingManager, execute: confirmRemoveManager } = useConfirmAction(
  {
    title: '解除主管指派',
    message: '確定要解除此員工的單位主管身分嗎？',
    confirmButtonText: '確認解除',
    type: 'warning',
    successMessage: '已解除主管指派',
  },
  async (manager: DepartmentManagerItem) => {
    await departmentsApi.removeDepartmentManager(manager.departmentId, manager.employeeId)
    await loadDepartmentManagers(manager.departmentId)
  },
)

const { loading: loadingTree, execute: loadDepartmentTree } = useAsyncAction(
  async (preferredSelectId?: number | null) => {
    const queryInactive = canViewInactiveDepartments.value && includeInactive.value
    const nodes = await departmentsApi.getDepartmentTree(queryInactive)
    treeData.value = nodes

    const targetId = preferredSelectId ?? selectedDepartmentId.value
    const resolvedNode =
      targetId !== null ? (findNodeInTree(nodes, targetId) ?? nodes[0] ?? null) : (nodes[0] ?? null)

    if (resolvedNode) {
      selectedDepartmentId.value = resolvedNode.id
      await nextTick()
      treeRef.value?.setCurrentKey(resolvedNode.id)
      await loadDepartmentDetail(resolvedNode.id)
    } else {
      selectedDepartmentId.value = null
      selectedDetail.value = null
      managers.value = []
    }
    return nodes
  },
)

const { loading: togglingDeactivate, execute: confirmDeactivate } = useConfirmAction(
  {
    title: '停用組織單位',
    message: '確定要停用此組織單位嗎？停用後一般員工將無法檢視，且須先停用所有下層運作中單位。',
    confirmButtonText: '確認停用',
    type: 'warning',
    successMessage: '組織單位已停用',
  },
  async (target: DepartmentDetail) => {
    const updated = await departmentsApi.updateDepartmentStatus(target.id, {
      status: 'INACTIVE',
      version: target.version,
    })
    await loadDepartmentTree(updated.id)
    return updated
  },
)

const { loading: togglingActivate, execute: confirmActivate } = useConfirmAction(
  {
    title: '重新啟用組織單位',
    message: '確定要重新啟用此組織單位嗎？若存在上層單位，其上層必須為運作中狀態。',
    confirmButtonText: '確認啟用',
    type: 'info',
    successMessage: '組織單位已重新啟用',
  },
  async (target: DepartmentDetail) => {
    const updated = await departmentsApi.updateDepartmentStatus(target.id, {
      status: 'ACTIVE',
      version: target.version,
    })
    await loadDepartmentTree(updated.id)
    return updated
  },
)

const statusActionLoading = computed(() => togglingDeactivate.value || togglingActivate.value)

function filterTreeNode(value: string, data: Record<string, unknown>): boolean {
  const keyword = value.trim().toLowerCase()
  if (!keyword) {
    return true
  }
  const name = String(data.name ?? '').toLowerCase()
  const code = String(data.code ?? '').toLowerCase()
  return name.includes(keyword) || code.includes(keyword)
}

watch(filterKeyword, (keyword) => {
  treeRef.value?.filter(keyword)
})

function handleIncludeInactiveChange(): void {
  void loadDepartmentTree(selectedDepartmentId.value)
}

function handleNodeClick(node: DepartmentNode): void {
  selectedDepartmentId.value = node.id
  void loadDepartmentDetail(node.id)
}

function openCreateCompanyDialog(): void {
  formDialogMode.value = 'create'
  formInitialUnitType.value = 'COMPANY'
  formInitialParentId.value = null
  formDialogVisible.value = true
}

function openCreateChildDialog(): void {
  if (!selectedDetail.value || !selectedChildMeta.value) {
    return
  }
  formDialogMode.value = 'create'
  formInitialUnitType.value = selectedChildMeta.value.unitType
  formInitialParentId.value = selectedDetail.value.id
  formDialogVisible.value = true
}

function openEditDialog(): void {
  if (!selectedDetail.value) {
    return
  }
  formDialogMode.value = 'edit'
  formInitialUnitType.value = selectedDetail.value.unitType
  formInitialParentId.value = selectedDetail.value.parentId
  formDialogVisible.value = true
}

function handleFormSaved(saved: DepartmentDetail): void {
  void loadDepartmentTree(saved.id)
}

onMounted(() => {
  void loadDepartmentTree()
})
</script>

<template>
  <PageContainer title="組織架構" description="檢視企業「公司 → 處 → 組」三層階層架構與組織單位資訊">
    <template #actions>
      <el-button
        :icon="Refresh"
        :loading="loadingTree"
        data-testid="btn-refresh-tree"
        @click="loadDepartmentTree(selectedDepartmentId)"
      >
        重新整理
      </el-button>

      <PermissionGuard :code="PERMISSION_CODES.DEPARTMENT_MANAGE">
        <el-button
          type="primary"
          :icon="Plus"
          data-testid="btn-create-company"
          @click="openCreateCompanyDialog"
        >
          新增公司
        </el-button>
      </PermissionGuard>
    </template>

    <div class="sh-master-detail">
      <!-- 左側：組織部門樹與關鍵字過濾 -->
      <el-card shadow="never" class="sh-surface-card" v-loading="loadingTree">
        <div class="sh-tree-toolbar">
          <el-input
            v-model="filterKeyword"
            clearable
            :prefix-icon="Search"
            placeholder="搜尋單位名稱或代碼"
            data-testid="department-filter-input"
          />

          <div v-if="canViewInactiveDepartments" class="sh-tree-toggle-row">
            <span>顯示已停用單位</span>
            <el-switch
              v-model="includeInactive"
              data-testid="toggle-include-inactive"
              @change="handleIncludeInactiveChange"
            />
          </div>
        </div>

        <el-empty v-if="!loadingTree && treeData.length === 0" description="目前尚無組織單位資料" />

        <el-tree
          v-else
          ref="treeRef"
          :data="treeData"
          node-key="id"
          :props="{ label: 'name', children: 'children' }"
          :filter-node-method="filterTreeNode"
          highlight-current
          default-expand-all
          :expand-on-click-node="false"
          data-testid="department-tree"
          @node-click="handleNodeClick"
        >
          <template #default="{ data }">
            <div
              class="sh-tree-node"
              :class="{ 'sh-tree-node--inactive': data.status === 'INACTIVE' }"
              :data-testid="`tree-node-${data.code}`"
            >
              <div class="sh-tree-node-main">
                <el-tag
                  size="small"
                  :type="DEPARTMENT_UNIT_TYPE_META[data.unitType as DepartmentUnitType].tagType"
                  effect="plain"
                >
                  {{ DEPARTMENT_UNIT_TYPE_META[data.unitType as DepartmentUnitType].label }}
                </el-tag>
                <span class="truncate font-medium">{{ data.name }}</span>
                <span class="sh-muted-text sh-mono-code">{{ data.code }}</span>
              </div>

              <StatusTag v-if="data.status === 'INACTIVE'" :status="data.status" size="small" />
            </div>
          </template>
        </el-tree>
      </el-card>

      <!-- 右側：選取組織單位詳情卡與管理操作區 -->
      <el-card shadow="never" class="sh-surface-card" v-loading="loadingDetail">
        <template v-if="selectedDetail" #header>
          <div class="sh-detail-header">
            <div class="flex flex-wrap items-center gap-2">
              <h2 class="sh-card-title" data-testid="detail-name">{{ selectedDetail.name }}</h2>
              <el-tag
                size="small"
                :type="DEPARTMENT_UNIT_TYPE_META[selectedDetail.unitType].tagType"
                effect="light"
              >
                {{ DEPARTMENT_UNIT_TYPE_META[selectedDetail.unitType].label }}
              </el-tag>
              <StatusTag :status="selectedDetail.status" size="small" />
            </div>

            <PermissionGuard :code="PERMISSION_CODES.DEPARTMENT_MANAGE">
              <div class="sh-detail-actions">
                <el-button
                  v-if="selectedChildMeta && selectedDetail.status === 'ACTIVE'"
                  type="primary"
                  plain
                  size="small"
                  :icon="Plus"
                  data-testid="btn-create-child"
                  @click="openCreateChildDialog"
                >
                  新增下層{{ selectedChildMeta.label }}
                </el-button>

                <el-button
                  size="small"
                  :icon="Edit"
                  data-testid="btn-edit-department"
                  @click="openEditDialog"
                >
                  編輯
                </el-button>

                <el-button
                  v-if="selectedDetail.status === 'ACTIVE'"
                  type="danger"
                  plain
                  size="small"
                  :loading="statusActionLoading"
                  data-testid="btn-deactivate-department"
                  @click="confirmDeactivate(selectedDetail)"
                >
                  停用
                </el-button>

                <el-button
                  v-else
                  type="success"
                  plain
                  size="small"
                  :loading="statusActionLoading"
                  data-testid="btn-activate-department"
                  @click="confirmActivate(selectedDetail)"
                >
                  重新啟用
                </el-button>
              </div>
            </PermissionGuard>
          </div>
        </template>

        <el-empty v-if="!selectedDetail" description="請由左側組織樹選取任一單位檢視詳情" />

        <el-descriptions v-else :column="2" border data-testid="department-detail-descriptions">
          <el-descriptions-item label="組織代碼">
            <span class="sh-mono-code" data-testid="detail-code">{{ selectedDetail.code }}</span>
          </el-descriptions-item>

          <el-descriptions-item label="組織層級">
            {{ DEPARTMENT_UNIT_TYPE_META[selectedDetail.unitType].label }}（{{
              selectedDetail.unitType
            }}）
          </el-descriptions-item>

          <el-descriptions-item label="上層組織">
            {{ selectedDetail.parentName ?? '無（最上層公司）' }}
          </el-descriptions-item>

          <el-descriptions-item label="業務狀態">
            <StatusTag :status="selectedDetail.status" show-code size="small" />
          </el-descriptions-item>

          <el-descriptions-item label="資料版本">
            <span class="sh-mono-code">v{{ selectedDetail.version }}</span>
          </el-descriptions-item>

          <el-descriptions-item label="建立時間">
            {{ formatDateTime(selectedDetail.createdAt) }}
          </el-descriptions-item>

          <el-descriptions-item label="最後更新時間" :span="2">
            {{ formatDateTime(selectedDetail.updatedAt) }}
          </el-descriptions-item>
        </el-descriptions>

        <div v-if="selectedDetail" class="mt-6" data-testid="department-managers-section">
          <div class="mb-3 flex items-center justify-between">
            <h3 class="text-base font-semibold">單位主管</h3>
            <PermissionGuard :code="PERMISSION_CODES.DEPARTMENT_MANAGE">
              <el-button
                v-if="selectedDetail.status === 'ACTIVE'"
                type="primary"
                plain
                size="small"
                :icon="Plus"
                data-testid="btn-assign-manager"
                @click="openAssignManagerDialog"
              >
                指派主管
              </el-button>
            </PermissionGuard>
          </div>

          <el-table
            v-loading="loadingManagers"
            :data="managers"
            size="small"
            stripe
            empty-text="尚未指派單位主管"
          >
            <el-table-column prop="employeeNo" label="員工編號" width="150">
              <template #default="{ row }">
                <span class="sh-mono-code">{{ row.employeeNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="fullName" label="姓名" min-width="100" />
            <el-table-column prop="jobTitle" label="職稱" width="100" />
            <el-table-column label="性質" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.managerType === 'PRIMARY' ? 'primary' : 'info'">
                  {{ row.managerType === 'PRIMARY' ? '正主管' : '副主管' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column v-if="canManageDepartments" label="操作" width="80" align="right">
              <template #default="{ row }">
                <el-button
                  link
                  type="danger"
                  size="small"
                  :loading="removingManager"
                  data-testid="btn-remove-manager"
                  @click="confirmRemoveManager(row)"
                >
                  解除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-card>
    </div>

    <el-dialog
      v-model="managerDialogVisible"
      title="指派單位主管"
      width="440px"
      destroy-on-close
      data-testid="assign-manager-dialog"
    >
      <el-alert
        v-if="assignErrorMessage"
        :title="assignErrorMessage"
        type="error"
        show-icon
        :closable="false"
        class="mb-4"
      />
      <el-form v-loading="loadingCandidates" label-width="88px" @submit.prevent="submitAssignManager">
        <el-form-item label="員工" required>
          <el-select
            v-model="assignEmployeeId"
            placeholder="請選擇在職或留職停薪員工"
            filterable
            class="w-full"
            data-testid="select-manager-employee"
          >
            <el-option
              v-for="emp in candidateEmployees"
              :key="emp.id"
              :label="`${emp.fullName}（${emp.employeeNo}｜${emp.departmentName}）`"
              :value="emp.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="主管性質" required>
          <el-radio-group v-model="assignManagerType">
            <el-radio value="PRIMARY">正主管</el-radio>
            <el-radio value="DEPUTY">副主管</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="managerDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :disabled="!assignEmployeeId"
          :loading="assigningManager"
          data-testid="btn-submit-assign-manager"
          @click="submitAssignManager"
        >
          確認指派
        </el-button>
      </template>
    </el-dialog>

    <DepartmentFormDialog
      v-model="formDialogVisible"
      :mode="formDialogMode"
      :initial-unit-type="formInitialUnitType"
      :initial-parent-id="formInitialParentId"
      :department="selectedDetail"
      :tree-nodes="treeData"
      @saved="handleFormSaved"
    />
  </PageContainer>
</template>
