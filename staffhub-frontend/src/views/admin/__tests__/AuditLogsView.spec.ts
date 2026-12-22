import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it, vi } from 'vitest'

import { auditLogsApi, type AuditLogDetail, type AuditLogPageResponse } from '@/api/auditLogs'
import AuditLogsView from '@/views/admin/AuditLogsView.vue'

const pushMock = vi.fn<(to: unknown) => Promise<void>>()
vi.mock('vue-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return {
    ...actual,
    useRoute: () => ({ query: {}, fullPath: '/admin/audit-logs' }),
    useRouter: () => ({ push: pushMock, replace: vi.fn<() => Promise<void>>() }),
  }
})

vi.mock('@/api/auditLogs', () => ({
  auditLogsApi: {
    listAuditLogs: vi.fn<() => Promise<AuditLogPageResponse>>().mockResolvedValue({
      items: [
        {
          id: 1,
          traceId: 'trace-12345678',
          actorUserId: 10,
          actorUsername: 'admin',
          module: 'DEPARTMENT',
          moduleLabel: '組織架構',
          action: 'UPDATE',
          actionLabel: '編輯',
          targetType: 'DEPARTMENT',
          targetId: '2',
          targetLabel: '技術處',
          ipAddress: '127.0.0.1',
          createdAt: '2026-12-21T10:00:00',
        },
      ],
      page: 1,
      size: 20,
      total: 1,
      totalPages: 1,
    }),
    getAuditLogById: vi.fn<(id: number) => Promise<AuditLogDetail>>().mockResolvedValue({
      id: 1,
      traceId: 'trace-12345678',
      actorUserId: 10,
      actorUsername: 'admin',
      module: 'DEPARTMENT',
      moduleLabel: '組織架構',
      action: 'UPDATE',
      actionLabel: '編輯',
      targetType: 'DEPARTMENT',
      targetId: '2',
      targetLabel: '技術處',
      ipAddress: '127.0.0.1',
      createdAt: '2026-12-21T10:00:00',
      beforeData: { name: '舊技術處' },
      afterData: { name: '技術處' },
      changedFields: [{ field: 'name', label: '組織名稱', before: '舊技術處', after: '技術處' }],
    }),
  },
}))

describe('AuditLogsView', () => {
  it('loads audit logs with Chinese labels and navigates to full detail page', async () => {
    pushMock.mockClear()
    const wrapper = mount(AuditLogsView, {
      global: {
        plugins: [ElementPlus],
      },
    })

    await flushPromises()

    expect(auditLogsApi.listAuditLogs).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('trace-12345678')
    expect(wrapper.text()).toContain('組織架構')
    expect(wrapper.text()).toContain('編輯')
    expect(wrapper.text()).toContain('技術處')

    await wrapper.get('[data-testid="view-audit-1"]').trigger('click')
    await flushPromises()

    expect(pushMock).toHaveBeenCalledWith({
      path: '/admin/audit-logs/1',
      query: { returnTo: '/admin/audit-logs' },
    })
  })
})
