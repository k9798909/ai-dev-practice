import { AxiosHeaders, type AxiosAdapter, type AxiosResponse } from 'axios'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { apiDownloadBlob, httpClient, registerErrorNotifier } from '../client'

describe('apiDownloadBlob', () => {
  const originalAdapter = httpClient.defaults.adapter

  afterEach(() => {
    httpClient.defaults.adapter = originalAdapter
    registerErrorNotifier(null)
  })

  it('returns raw CSV blob and content-disposition header on success', async () => {
    const csvBlob = new Blob(['\uFEFF工號,姓名\r\n'], { type: 'text/csv;charset=utf-8' })
    const adapter: AxiosAdapter = async (config) =>
      ({
        data: csvBlob,
        status: 200,
        statusText: 'OK',
        headers: new AxiosHeaders({
          'content-type': 'text/csv; charset=UTF-8',
          'content-disposition': 'attachment; filename="leave-monthly-report-2026-12.csv"',
        }),
        config,
      }) as AxiosResponse
    httpClient.defaults.adapter = adapter

    const result = await apiDownloadBlob('/api/hr/leaves/monthly-report/export', {
      params: { month: '2026-12' },
    })

    expect(result.blob).toBe(csvBlob)
    expect(result.contentDisposition).toContain('leave-monthly-report-2026-12.csv')
  })

  it('parses HTTP 200 JSON error envelope inside blob instead of returning it as a file', async () => {
    const notifier = vi.fn<(err: unknown) => void>()
    registerErrorNotifier(notifier)
    const jsonBlob = new Blob(
      [JSON.stringify({ status: '03', message: '無效的月份區間', data: null, errors: null, traceId: 't-1' })],
      { type: 'application/json' },
    )
    const adapter: AxiosAdapter = async (config) =>
      ({
        data: jsonBlob,
        status: 200,
        statusText: 'OK',
        headers: new AxiosHeaders({ 'content-type': 'application/json' }),
        config,
      }) as AxiosResponse
    httpClient.defaults.adapter = adapter

    await expect(apiDownloadBlob('/api/hr/leaves/monthly-report/export')).rejects.toMatchObject({
      status: '03',
      message: '無效的月份區間',
    })
    expect(notifier).toHaveBeenCalledTimes(1)
  })

  it('preserves backend JSON message from blob on HTTP 403 error', async () => {
    const notifier = vi.fn<(err: unknown) => void>()
    registerErrorNotifier(notifier)
    const jsonBlob = new Blob(
      [JSON.stringify({ status: '403', message: '權限不足，無法匯出', data: null, errors: null, traceId: 't-2' })],
      { type: 'application/json' },
    )
    const adapter: AxiosAdapter = async (config) => {
      throw Object.assign(new Error('Forbidden'), {
        isAxiosError: true,
        config,
        response: {
          data: jsonBlob,
          status: 403,
          statusText: 'Forbidden',
          headers: new AxiosHeaders({ 'content-type': 'application/json' }),
          config,
        },
      })
    }
    httpClient.defaults.adapter = adapter

    await expect(apiDownloadBlob('/api/hr/leaves/monthly-report/export')).rejects.toMatchObject({
      httpStatus: 403,
      status: '403',
      message: '權限不足，無法匯出',
    })
    expect(notifier).toHaveBeenCalledTimes(1)
  })
})
