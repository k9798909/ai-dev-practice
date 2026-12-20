<script setup lang="ts">
import { ref, watch } from 'vue'

import {
  adminApi,
  ROLE_DISPLAY_NAMES,
  type AdminUserDetail,
  type AdminUserListItem,
  type RoleWithPermissions,
} from '@/api/admin'
import { useFormAction } from '@/composables/useFormAction'

const props = defineProps<{
  modelValue: boolean
  user: AdminUserListItem | null
  roles: RoleWithPermissions[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [user: AdminUserDetail]
}>()

const selectedRoleCodes = ref<string[]>([])

const {
  loading: submitting,
  errorMessage,
  traceId,
  fieldErrors,
  reset: resetErrors,
  execute: submitRoles,
} = useFormAction(async () => {
  if (!props.user) {
    return
  }
  const saved = await adminApi.updateUserRoles(props.user.id, {
    roleCodes: selectedRoleCodes.value,
    version: props.user.version,
  })
  emit('saved', saved)
  emit('update:modelValue', false)
  return saved
})

watch(
  () => props.modelValue,
  (visible) => {
    if (visible && props.user) {
      resetErrors()
      selectedRoleCodes.value = [...props.user.roles]
    }
  },
)

function handleSubmit(): void {
  if (selectedRoleCodes.value.length === 0) {
    return
  }
  void submitRoles()
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="指派帳號角色"
    width="480px"
    destroy-on-close
    data-testid="user-roles-dialog"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-alert
      v-if="errorMessage"
      :title="errorMessage"
      :description="traceId ? `追蹤碼：${traceId}` : undefined"
      type="error"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-alert
      title="變更角色後，該帳號所有活躍登入 Session 將立即失效，需重新登入以載入最新權限。"
      type="warning"
      show-icon
      :closable="false"
      class="mb-4"
    />

    <el-form v-if="user" label-width="88px" @submit.prevent="handleSubmit">
      <el-form-item label="登入帳號">
        <span class="sh-mono-code font-semibold">{{ user.username }}</span>
      </el-form-item>

      <el-form-item label="持有角色" :error="fieldErrors.roleCodes" required>
        <el-checkbox-group v-model="selectedRoleCodes" :disabled="submitting">
          <div class="flex flex-col gap-2">
            <el-checkbox v-for="role in roles" :key="role.code" :value="role.code">
              <span class="font-medium">{{
                role.name || ROLE_DISPLAY_NAMES[role.code] || role.code
              }}</span>
              <span class="sh-muted-text sh-mono-code ml-1 text-xs">({{ role.code }})</span>
            </el-checkbox>
          </div>
        </el-checkbox-group>
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="flex justify-end gap-2">
        <el-button :disabled="submitting" @click="emit('update:modelValue', false)">取消</el-button>
        <el-button
          type="primary"
          data-testid="btn-submit-user-roles"
          :disabled="selectedRoleCodes.length === 0"
          :loading="submitting"
          @click="handleSubmit"
        >
          儲存角色
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
