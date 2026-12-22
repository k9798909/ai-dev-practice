import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it, vi } from 'vitest'

import { auditLogsApi, type AuditLogDetail, type AuditLogPageResponse } from '@/api/auditLogs'
import AuditLogsView from '@/views/admin/AuditLogsView.vue'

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
          action: 'UPDATE',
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
      action: 'UPDATE',
      targetType: 'DEPARTMENT',
      targetId: '2',
      targetLabel: '技術處',
      ipAddress: '127.0.0.1',
      createdAt: '2026-12-21T10:00:00',
      beforeData: { name: '舊技術處' },
      afterData: { name: '技術處' },
      changedFields: [{ field: 'name', before: '舊技術處', after: '技術處' }],
    }),
  },
}))

describe('AuditLogsView', () => {
  it('loads audit logs and opens detail diff drawer', async () => {
    const wrapper = mount(AuditLogsView, {
      global: {
        plugins: [ElementPlus],
      },
    })

    await flushPromises()

    expect(auditLogsApi.listAuditLogs).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('trace-12345678')
    expect(wrapper.text()).toContain('技術處')

    await wrapper.get('[data-testid="view-audit-1"]').trigger('click')
    await flushPromises()

    expect(auditLogsApi.getAuditLogById).toHaveBeenCalledWith(1)
  })
})
