import type { Pinia } from 'pinia'
import { createRouter, createWebHistory, type Router, type RouteRecordRaw } from 'vue-router'

import { PERMISSION_CODES } from '@/api/types'
import { registerUnauthorizedHandler } from '@/api/client'
import AppLayout from '@/components/layout/AppLayout.vue'
import { useAuthStore } from '@/stores/auth'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'
import DepartmentListView from '@/views/departments/DepartmentListView.vue'
import EmployeeListView from '@/views/employees/EmployeeListView.vue'
import ProfileView from '@/views/employees/ProfileView.vue'
import ChangePasswordView from '@/views/ChangePasswordView.vue'
import RolePermissionView from '@/views/admin/RolePermissionView.vue'
import ParamListView from '@/views/admin/ParamListView.vue'
import MenuListView from '@/views/admin/MenuListView.vue'
import AuditLogsView from '@/views/admin/AuditLogsView.vue'
import AuditLogDetailView from '@/views/admin/AuditLogDetailView.vue'
import UserListView from '@/views/admin/UserListView.vue'
import MyLeavesView from '@/views/leaves/MyLeavesView.vue'
import LeaveCreateView from '@/views/leaves/LeaveCreateView.vue'
import LeaveDetailView from '@/views/leaves/LeaveDetailView.vue'
import LeaveApprovalsView from '@/views/leaves/LeaveApprovalsView.vue'
import HrLeavesView from '@/views/leaves/HrLeavesView.vue'
import HrLeaveMonthlyReportView from '@/views/leaves/HrLeaveMonthlyReportView.vue'
import MyLeaveBalancesView from '@/views/leaves/MyLeaveBalancesView.vue'
import HrLeaveBalancesView from '@/views/leaves/HrLeaveBalancesView.vue'
import NotificationListView from '@/views/notifications/NotificationListView.vue'
import { sanitizeRedirectPath } from './redirect'

declare module 'vue-router' {
  interface RouteMeta {
    /** 必須登入才能存取 */
    requiresAuth?: boolean
    /** 僅限未登入訪客存取（已登入自動導回首頁） */
    guestOnly?: boolean
    /** 必須具備任一指定權限碼（僅供 UX 導航，實際授權由後端把關） */
    requiredAnyPermissions?: readonly string[]
    /** 頁面標題 */
    title?: string
  }
}

/**
 * 應用程式路由定義（抽出匯出以供測試建立獨立記憶體路由實例）。
 * 受保護路由統一掛載於 AppLayout 企業後台主框架之下。
 */
export const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: LoginView,
    meta: {
      guestOnly: true,
      title: '登入 - StaffHub',
    },
  },
  {
    path: '/',
    component: AppLayout,
    meta: {
      requiresAuth: true,
    },
    children: [
      {
        path: '',
        name: 'home',
        component: HomeView,
        meta: {
          requiresAuth: true,
          title: '首頁 - StaffHub',
        },
      },
      {
        path: 'departments',
        name: 'departments',
        component: DepartmentListView,
        meta: {
          requiresAuth: true,
          title: '組織架構 - StaffHub',
        },
      },
      {
        path: 'employees',
        name: 'employees',
        component: EmployeeListView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.EMPLOYEE_READ, PERMISSION_CODES.EMPLOYEE_DEPT],
          title: '員工管理 - StaffHub',
        },
      },
      {
        path: 'profile',
        name: 'profile',
        component: ProfileView,
        meta: {
          requiresAuth: true,
          title: '個人資料 - StaffHub',
        },
      },
      {
        path: 'change-password',
        name: 'change-password',
        component: ChangePasswordView,
        meta: {
          requiresAuth: true,
          title: '修改密碼 - StaffHub',
        },
      },
      {
        path: 'admin/users',
        name: 'admin-users',
        component: UserListView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
          title: '帳號管理 - StaffHub',
        },
      },
      {
        path: 'admin/roles',
        name: 'admin-roles',
        component: RolePermissionView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
          title: '角色與權限 - StaffHub',
        },
      },
      {
        path: 'admin/params',
        name: 'admin-params',
        component: ParamListView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
          title: '參數維護 - StaffHub',
        },
      },
      {
        path: 'admin/menus',
        name: 'admin-menus',
        component: MenuListView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN],
          title: '選單管理 - StaffHub',
        },
      },
      {
        path: 'admin/audit-logs',
        name: 'admin-audit-logs',
        component: AuditLogsView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.AUDIT_READ],
          title: '操作稽核日誌 - StaffHub',
        },
      },
      {
        path: 'admin/audit-logs/:id',
        name: 'admin-audit-log-detail',
        component: AuditLogDetailView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.AUDIT_READ],
          title: '稽核日誌詳情 - StaffHub',
        },
      },
      {
        path: 'leaves',
        name: 'my-leaves',
        component: MyLeavesView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_SELF],
          title: '我的請假單 - StaffHub',
        },
      },
      {
        path: 'leaves/balances',
        name: 'my-leave-balances',
        component: MyLeaveBalancesView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_SELF],
          title: '我的假別額度 - StaffHub',
        },
      },
      {
        path: 'leaves/new',
        name: 'leave-create',
        component: LeaveCreateView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_SELF],
          title: '新增請假單 - StaffHub',
        },
      },
      {
        path: 'leaves/approvals',
        name: 'leave-approvals',
        component: LeaveApprovalsView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_APPROVE],
          title: '請假簽核 - StaffHub',
        },
      },
      {
        path: 'leaves/:id',
        name: 'leave-detail',
        component: LeaveDetailView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [
            PERMISSION_CODES.LEAVE_SELF,
            PERMISSION_CODES.LEAVE_APPROVE,
            PERMISSION_CODES.LEAVE_READ,
          ],
          title: '請假單明細 - StaffHub',
        },
      },
      {
        path: 'hr/leaves',
        name: 'hr-leaves',
        component: HrLeavesView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_READ],
          title: '假單查詢 - StaffHub',
        },
      },
      {
        path: 'hr/leaves/monthly-report',
        name: 'hr-leave-monthly-report',
        component: HrLeaveMonthlyReportView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_READ],
          title: '請假月報 - StaffHub',
        },
      },
      {
        path: 'hr/leave-balances',
        name: 'hr-leave-balances',
        component: HrLeaveBalancesView,
        meta: {
          requiresAuth: true,
          requiredAnyPermissions: [PERMISSION_CODES.LEAVE_READ, PERMISSION_CODES.LEAVE_MANAGE],
          title: '假別額度管理 - StaffHub',
        },
      },
      {
        path: 'notifications',
        name: 'notifications',
        component: NotificationListView,
        meta: {
          requiresAuth: true,
          title: '站內通知 - StaffHub',
        },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

/**
 * 安裝全域認證路由守衛：
 * 1. 首次進入且尚未初始化登入狀態時，先向後端呼叫 fetchMe() 同步狀態。
 * 2. 未登入者存取受保護路由時，安全攜帶 redirect 參數導向 /login。
 * 3. 已登入者存取訪客限定路由（如 /login）時，導回首頁 /。
 *
 * @param targetRouter Vue Router 實例
 * @param pinia 選用的 Pinia 實例（測試環境可顯式注入）
 */
export function installAuthGuard(targetRouter: Router, pinia?: Pinia): void {
  targetRouter.beforeEach(async (to) => {
    const authStore = useAuthStore(pinia)

    if (!authStore.initialized) {
      await authStore.fetchMe()
    }

    if (to.matched.some((record) => record.meta.requiresAuth) && !authStore.isAuthenticated) {
      const safeRedirect = sanitizeRedirectPath(to.fullPath, '')
      return safeRedirect
        ? { name: 'login', query: { redirect: safeRedirect } }
        : { name: 'login' }
    }

    if (to.meta.guestOnly && authStore.isAuthenticated) {
      return authStore.mustChangePassword ? { name: 'change-password' } : { name: 'home' }
    }

    // 強制改密護欄：未完成改密前一律導向 /change-password
    if (
      authStore.isAuthenticated &&
      authStore.mustChangePassword &&
      to.name !== 'change-password'
    ) {
      return { name: 'change-password' }
    }

    const requiredAny = to.meta.requiredAnyPermissions
    if (requiredAny && requiredAny.length > 0) {
      const allowed = requiredAny.some((code) => authStore.hasPermission(code))
      if (!allowed) {
        return { name: 'home' }
      }
    }

    return true
  })
}

/**
 * 綁定 API Client 全域 401 未授權回呼：
 * 清空本地認證狀態，並在目前不在登入頁時安全導向 /login。
 *
 * @param targetRouter Vue Router 實例
 * @param pinia 選用的 Pinia 實例（測試環境可顯式注入）
 */
export function setupUnauthorizedRedirect(targetRouter: Router, pinia?: Pinia): void {
  registerUnauthorizedHandler(async () => {
    const authStore = useAuthStore(pinia)
    authStore.clearAuthState()

    if (targetRouter.currentRoute.value.name === 'login') {
      return
    }

    const safeRedirect = sanitizeRedirectPath(targetRouter.currentRoute.value.fullPath, '')
    await targetRouter.replace(
      safeRedirect ? { name: 'login', query: { redirect: safeRedirect } } : { name: 'login' },
    )
  })
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

installAuthGuard(router)

export default router
