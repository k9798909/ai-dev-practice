<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'

import { departmentsApi, type DepartmentNode } from '@/api/departments'
import {
  buildDefaultEmployeeNoPrefix,
  employeesApi,
  type AvailableUserOption,
  type EmployeeDetail,
} from '@/api/employees'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  modelValue: boolean
  mode: 'create' | 'edit'
  employee: EmployeeDetail | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [employee: EmployeeDetail]
}>()

interface FlatDeptOption {
  id: number
  label: string
  status: string
}

const form = reactive({
  employeeNo: '',
  fullName: '',
  email: '',
  phone: '',
  jobTitle: '',
  departmentId: undefined as number | undefined,
  userId: undefined as number | undefined,
  hireDate: '',
})

const departmentOptions = ref<FlatDeptOption[]>([])
const availableUsers = ref<AvailableUserOption[]>([])
const loadingOptions = ref(false)

const dialogTitle = computed(() => (props.mode === 'create' ? '新增員工' : '編輯員工資料'))

const mergedUserOptions = computed(() => {
  const list = [...availableUsers.value]
  if (
    props.mode === 'edit' &&
    props.employee?.userId != null &&
    props.employee.username &&
    !list.some((u) => u.id === props.employee?.userId)
  ) {
    list.unshift({
      id: props.employee.userId,
      username: `${props.employee.username}（目前綁定）`,
      status: 'ACTIVE',
    })
  }
  return list
})

function flattenDepartments(nodes: DepartmentNode[], depth = 0): FlatDeptOption[] {
  const result: FlatDeptOption[] = []
  for (const node of nodes) {
    const indent = depth > 0 ? `${'　'.repeat(depth)}└ ` : ''
    result.push({
      id: node.id,
      label: `${indent}${node.name}（${node.code}）`,
      status: node.status,
    })
    if (node.children.length > 0) {
      result.push(...flattenDepartments(node.children, depth + 1))
    }
  }
  return result
}

async function loadSelectOptions(): Promise<void> {
  loadingOptions.value = true
  try {
    const [tree, users] = await Promise.all([
      departmentsApi.getDepartmentTree(false),
      employeesApi.listAvailableUsers(),
    ])
    departmentOptions.value = flattenDepartments(tree)
    availableUsers.value = users
  } finally {
    loadingOptions.value = false
  }
}

const { loading: submitting, errorMessage, fieldErrors, reset: resetErrors, execute: submitForm } =
  useFormAction(async () => {
    const basePayload = {
      employeeNo: form.employeeNo.trim(),
      fullName: form.fullName.trim(),
      email: form.email.trim(),
      phone: form.phone.trim() || null,
      jobTitle: form.jobTitle.trim(),
      departmentId: form.departmentId as number,
      userId: form.userId ?? null,
      hireDate: form.hireDate,
    }

    const saved =
      props.mode === 'create'
        ? await employeesApi.createEmployee(basePayload)
        : await employeesApi.updateEmployee(props.employee!.id, {
            ...basePayload,
            version: props.employee!.version,
          })

    emit('saved', saved)
    emit('update:modelValue', false)
    return saved
  })

function initForm(): void {
  resetErrors()
  if (props.mode === 'create') {
    form.employeeNo = buildDefaultEmployeeNoPrefix()
    form.fullName = ''
    form.email = ''
    form.phone = ''
    form.jobTitle = ''
    form.departmentId = undefined
    form.userId = undefined
    form.hireDate = new Intl.DateTimeFormat('en-CA', {
      timeZone: 'Asia/Taipei',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date())
  } else if (props.employee) {
    form.employeeNo = props.employee.employeeNo
    form.fullName = props.employee.fullName
    form.email = props.employee.email
    form.phone = props.employee.phone ?? ''
    form.jobTitle = props.employee.jobTitle
    form.departmentId = props.employee.departmentId
    form.userId = props.employee.userId ?? undefined
    form.hireDate = props.employee.hireDate
  }
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      initForm()
      void loadSelectOptions()
    }
  },
)

function handleSubmit(): void {
  void submitForm()
}

function handleClose(): void {
  emit('update:modelValue', false)
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="560px"
    destroy-on-close
    data-testid="employee-form-dialog"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-alert
      v-if="errorMessage"
      :title="errorMessage"
      type="error"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-form v-loading="loadingOptions" label-width="100px" @submit.prevent="handleSubmit">
      <el-form-item label="員工編號" :error="fieldErrors.employeeNo" required>
        <el-input
          v-model="form.employeeNo"
          placeholder="例如 EMP-20261220-0001"
          data-testid="input-employee-no"
        />
      </el-form-item>

      <el-form-item label="姓名" :error="fieldErrors.fullName" required>
        <el-input v-model="form.fullName" placeholder="請輸入員工姓名" data-testid="input-full-name" />
      </el-form-item>

      <el-form-item label="所屬組織" :error="fieldErrors.departmentId" required>
        <el-select
          v-model="form.departmentId"
          placeholder="請選擇所屬組織單位"
          class="w-full"
          filterable
          data-testid="select-department"
        >
          <el-option
            v-for="opt in departmentOptions"
            :key="opt.id"
            :label="opt.label"
            :value="opt.id"
          />
        </el-select>
      </el-form-item>

      <el-form-item label="職稱" :error="fieldErrors.jobTitle" required>
        <el-input v-model="form.jobTitle" placeholder="例如：工程師、組長" data-testid="input-job-title" />
      </el-form-item>

      <el-form-item label="公司信箱" :error="fieldErrors.email" required>
        <el-input v-model="form.email" placeholder="name@staffhub.local" data-testid="input-email" />
      </el-form-item>

      <el-form-item label="聯絡電話" :error="fieldErrors.phone">
        <el-input v-model="form.phone" placeholder="選填" data-testid="input-phone" />
      </el-form-item>

      <el-form-item label="到職日期" :error="fieldErrors.hireDate" required>
        <el-date-picker
          v-model="form.hireDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="請選擇到職日期"
          class="w-full"
          data-testid="input-hire-date"
        />
      </el-form-item>

      <el-form-item label="綁定帳號" :error="fieldErrors.userId">
        <el-select
          v-model="form.userId"
          placeholder="選填（可先建檔再開通登入帳號）"
          class="w-full"
          clearable
          filterable
          data-testid="select-user"
        >
          <el-option
            v-for="u in mergedUserOptions"
            :key="u.id"
            :label="u.username"
            :value="u.id"
          />
        </el-select>
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="handleClose">取消</el-button>
      <el-button type="primary" :loading="submitting" data-testid="btn-submit-employee" @click="handleSubmit">
        儲存
      </el-button>
    </template>
  </el-dialog>
</template>
