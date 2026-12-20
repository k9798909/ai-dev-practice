<script setup lang="ts">
import { computed, reactive, watch } from 'vue'

import {
  employeesApi,
  EMPLOYMENT_STATUS_META,
  type EmployeeDetail,
  type EmployeeListItem,
  type EmploymentStatus,
} from '@/api/employees'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  modelValue: boolean
  employee: EmployeeListItem | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [employee: EmployeeDetail]
}>()

const form = reactive({
  employmentStatus: 'ACTIVE' as EmploymentStatus,
  resignDate: '' as string,
})

const statusOptions = computed(() => {
  const current = props.employee?.employmentStatus
  return (['ACTIVE', 'ON_LEAVE', 'RESIGNED'] as EmploymentStatus[]).map((value) => ({
    value,
    label: EMPLOYMENT_STATUS_META[value].label,
    disabled: value === current,
  }))
})

const isResigned = computed(() => form.employmentStatus === 'RESIGNED')

const { loading: submitting, errorMessage, fieldErrors, reset: resetErrors, execute: submitStatus } =
  useFormAction(async () => {
    if (!props.employee) {
      return
    }
    const saved = await employeesApi.updateEmployeeStatus(props.employee.id, {
      employmentStatus: form.employmentStatus,
      resignDate: form.employmentStatus === 'RESIGNED' ? form.resignDate || null : null,
      version: props.employee.version,
    })
    emit('saved', saved)
    emit('update:modelValue', false)
    return saved
  })

watch(
  () => props.modelValue,
  (visible) => {
    if (visible && props.employee) {
      resetErrors()
      const current = props.employee.employmentStatus
      form.employmentStatus = current === 'ACTIVE' ? 'ON_LEAVE' : 'ACTIVE'
      form.resignDate = ''
    }
  },
)

function handleSubmit(): void {
  void submitStatus()
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="變更在職狀態"
    width="460px"
    destroy-on-close
    data-testid="employee-status-dialog"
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

    <el-alert
      v-if="isResigned"
      title="變更為離職時，系統將於同一交易內自動解除該員工在所有單位的主管指派紀錄。"
      type="warning"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-form v-if="employee" label-width="96px" @submit.prevent="handleSubmit">
      <el-form-item label="員工">
        <span class="font-medium">{{ employee.fullName }}</span>
        <span class="sh-muted-text sh-mono-code ml-2 text-xs">{{ employee.employeeNo }}</span>
      </el-form-item>

      <el-form-item label="目標狀態" :error="fieldErrors.employmentStatus" required>
        <el-select v-model="form.employmentStatus" class="w-full" data-testid="select-target-status">
          <el-option
            v-for="opt in statusOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
            :disabled="opt.disabled"
          />
        </el-select>
      </el-form-item>

      <el-form-item v-if="isResigned" label="離職日期" :error="fieldErrors.resignDate" required>
        <el-date-picker
          v-model="form.resignDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="請選擇離職日期"
          class="w-full"
          data-testid="input-resign-date"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button
        type="primary"
        :loading="submitting"
        data-testid="btn-submit-status"
        @click="handleSubmit"
      >
        確認變更
      </el-button>
    </template>
  </el-dialog>
</template>
