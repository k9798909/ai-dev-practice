import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { departmentsApi } from '@/api/departments'
import { leavesApi } from '@/api/leaves'
import HrLeaveMonthlyReportView from '@/views/leaves/HrLeaveMonthlyReportView.vue'

vi.mock('@/api/departments', () => ({
  departmentsApi: {
    getDepartmentTree: vi.fn<() => Promise<unknown>>(),
  },
}))

vi.mock('@/api/leaves', () => ({
  leavesApi: {
    getMonthlyReport: vi.fn<() => Promise<unknown>>(),
    exportMonthlyReportCsv: vi.fn<() => Promise<unknown>>(),
  },
}))

describe('HrLeaveMonthlyReportView', () => {
  it('loads monthly report KPI cards and triggers CSV export with current filters', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)

    vi.mocked(departmentsApi.getDepartmentTree).mockResolvedValue([
      {
        id: 1,
        code: 'HQ',
        name: '總公司',
        unitType: 'COMPANY',
        parentId: null,
        status: 'ACTIVE',
        version: 0,
        createdAt: '',
        updatedAt: '',
        children: [],
      },
    ])
    vi.mocked(leavesApi.getMonthlyReport).mockResolvedValue({
      summary: {
        month: '2026-12',
        totalEmployees: 3,
        employeesWithLeave: 2,
        employeesWithoutLeave: 1,
        totalApprovedDays: 2.5,
        totalPendingDays: 0.5,
      },
      leaveTypes: [
        { key: 'ANNUAL', label: '特休' },
        { key: 'SICK', label: '病假' },
      ],
      items: [
        {
          employeeId: 10,
          employeeNo: 'E001',
          employeeName: '王小明',
          departmentId: 1,
          departmentName: '總公司',
          employmentStatus: 'ACTIVE',
          approvedTotalDays: 1.5,
          approvedCount: 1,
          pendingDays: 0.5,
          pendingCount: 1,
          daysByType: { ANNUAL: 1.5, SICK: 0 },
        },
      ],
      total: 1,
      page: 1,
      size: 20,
    })

    const mockBlob = new Blob(['\uFEFF工號,姓名\r\n'], { type: 'text/csv;charset=utf-8' })
    vi.mocked(leavesApi.exportMonthlyReportCsv).mockResolvedValue({
      blob: mockBlob,
      contentDisposition: 'attachment; filename="leave-monthly-report-2026-12.csv"',
    })

    const createObjectURL = vi.fn<(obj: Blob | MediaSource) => string>(() => 'blob:mock-url')
    const revokeObjectURL = vi.fn<(url: string) => void>()
    vi.stubGlobal('URL', { ...URL, createObjectURL, revokeObjectURL })

    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/hr/leaves/monthly-report', component: HrLeaveMonthlyReportView },
        { path: '/hr/leaves', component: { template: '<div />' } },
      ],
    })
    await router.push('/hr/leaves/monthly-report?month=2026-12')
    await router.isReady()

    const wrapper = mount(HrLeaveMonthlyReportView, {
      global: {
        plugins: [pinia, router],
        stubs: {
          PageContainer: {
            template: '<div><slot name="actions" /><slot /></div>',
          },
          FilterBar: { template: '<div><slot /></div>' },
          DataTableCard: { template: '<div><slot /></div>' },
          'el-card': { template: '<div><slot /></div>' },
          'el-button': {
            template: '<button @click="$emit(\'click\')"><slot /></button>',
          },
          'el-date-picker': true,
          'el-select': true,
          'el-option': true,
          'el-input': true,
          'el-table': { template: '<div><slot /></div>' },
          'el-table-column': true,
          'el-tag': true,
        },
      },
    })

    await flushPromises()

    expect(leavesApi.getMonthlyReport).toHaveBeenCalledWith(
      expect.objectContaining({ month: '2026-12', attendance: 'ALL', page: 1, size: 20 }),
    )
    expect(wrapper.text()).toContain('統計人數')
    expect(wrapper.text()).toContain('2.5')

    const exportBtn = wrapper.findAll('button').find((b) => b.text().includes('匯出 CSV'))
    expect(exportBtn).toBeTruthy()
    await exportBtn!.trigger('click')
    await flushPromises()

    expect(leavesApi.exportMonthlyReportCsv).toHaveBeenCalledWith(
      expect.objectContaining({ month: '2026-12', attendance: 'ALL' }),
    )
    expect(createObjectURL).toHaveBeenCalledWith(mockBlob)
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:mock-url')
  })
})
