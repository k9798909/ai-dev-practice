import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import {
  apiClient,
  ApiClientError,
  apiRequest,
  readCookie,
  registerUnauthorizedHandler,
} from '../client'
import { API_STATUS, type ApiResponse } from '../types'

/**
 * 清除目前 jsdom 環境中的 XSRF-TOKEN Cookie，避免測試案例互相干擾。
 */
function clearXsrfCookie(): void {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/'
}

/**
 * 建立模擬 JSON Response 物件（對齊 ADR-003 五欄位信封與 X-Trace-Id 標頭）。
 */
function createJsonResponse<T>(
  body: ApiResponse<T>,
  httpStatus = 200,
  extraHeaders: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status: httpStatus,
    headers: {
      'Content-Type': 'application/json',
      'X-Trace-Id': body.traceId,
      ...extraHeaders,
    },
  })
}

describe('統一 API Client（src/api/client.ts）', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    clearXsrfCookie()
    registerUnauthorizedHandler(null)
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    clearXsrfCookie()
    registerUnauthorizedHandler(null)
    vi.unstubAllGlobals()
  })

  it('GET 請求應固定帶 credentials: include 與 Accept，且成功時（200 / "00"）直接解包 data', async () => {
    const traceId = 'trace-get-001'
    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.SUCCESS,
          message: '成功',
          data: { id: 7, username: 'alice' },
          errors: null,
          traceId,
        },
        200,
      ),
    )

    const result = await apiClient.get<{ id: number; username: string }>('/api/auth/me')

    expect(result).toEqual({ id: 7, username: 'alice' })
    expect(fetchMock).toHaveBeenCalledTimes(1)

    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/auth/me')
    expect(init?.method).toBe('GET')
    expect(init?.credentials).toBe('include')

    const headers = new Headers(init?.headers)
    expect(headers.get('Accept')).toBe('application/json')
    expect(headers.get('X-XSRF-TOKEN')).toBeNull()
  })

  it('非安全方法在已有 XSRF-TOKEN Cookie 時，應正確 URL decode 並帶入 X-XSRF-TOKEN Header', async () => {
    const rawToken = 'csrf-token/with+special=chars'
    document.cookie = `OTHER=1; path=/`
    document.cookie = `XSRF-TOKEN=${encodeURIComponent(rawToken)}; path=/`

    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.SUCCESS,
          message: '登出成功',
          data: null,
          errors: null,
          traceId: 'trace-post-csrf-001',
        },
        200,
      ),
    )

    const result = await apiClient.post<null>('/api/auth/logout', { reason: 'manual' })

    expect(result).toBeNull()
    expect(readCookie('XSRF-TOKEN')).toBe(rawToken)
    expect(fetchMock).toHaveBeenCalledTimes(1)

    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/auth/logout')
    expect(init?.credentials).toBe('include')

    const headers = new Headers(init?.headers)
    expect(headers.get('X-XSRF-TOKEN')).toBe(rawToken)
    expect(headers.get('Content-Type')).toBe('application/json')
    expect(headers.get('Accept')).toBe('application/json')
  })

  it('非安全方法若尚無 XSRF-TOKEN Cookie，應先自動打 GET /api/auth/csrf 握手後再帶上 X-XSRF-TOKEN', async () => {
    const issuedToken = `csrf-${crypto.randomUUID()}`

    fetchMock
      .mockImplementationOnce(async () => {
        document.cookie = `XSRF-TOKEN=${encodeURIComponent(issuedToken)}; path=/`
        return createJsonResponse(
          {
            status: API_STATUS.SUCCESS,
            message: '成功',
            data: null,
            errors: null,
            traceId: 'trace-csrf-handshake',
          },
          200,
        )
      })
      .mockResolvedValueOnce(
        createJsonResponse(
          {
            status: API_STATUS.SUCCESS,
            message: '登入成功',
            data: { id: 1, username: 'admin' },
            errors: null,
            traceId: 'trace-login-after-csrf',
          },
          200,
        ),
      )

    const dynamicSecret = crypto.randomUUID()
    const user = await apiClient.post<{ id: number; username: string }>('/api/auth/login', {
      username: 'admin',
      password: dynamicSecret,
    })

    expect(user).toEqual({ id: 1, username: 'admin' })
    expect(fetchMock).toHaveBeenCalledTimes(2)

    const [csrfUrl, csrfInit] = fetchMock.mock.calls[0]!
    expect(csrfUrl).toBe('/api/auth/csrf')
    expect(csrfInit?.method).toBe('GET')
    expect(csrfInit?.credentials).toBe('include')

    const [loginUrl, loginInit] = fetchMock.mock.calls[1]!
    expect(loginUrl).toBe('/api/auth/login')
    expect(loginInit?.method).toBe('POST')
    expect(loginInit?.credentials).toBe('include')
    expect(new Headers(loginInit?.headers).get('X-XSRF-TOKEN')).toBe(issuedToken)
  })

  it('HTTP 200 但 status = "02"（輸入參數驗證失敗）時，應拋出 ApiClientError 並完整保留 errors 與 traceId', async () => {
    const traceId = 'trace-validation-02'
    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.VALIDATION_ERROR,
          message: '輸入參數驗證失敗',
          data: null,
          errors: [
            { field: 'username', message: '帳號不可為空白' },
            { field: 'password', message: '密碼不可為空白' },
          ],
          traceId,
        },
        200,
      ),
    )

    let caughtError: unknown
    try {
      await apiRequest('/api/auth/login', {
        method: 'POST',
        body: { username: '', password: '' },
        skipCsrf: true,
      })
    } catch (error) {
      caughtError = error
    }

    expect(caughtError).toBeInstanceOf(ApiClientError)
    const apiError = caughtError as ApiClientError
    expect(apiError.httpStatus).toBe(200)
    expect(apiError.status).toBe('02')
    expect(apiError.message).toBe('輸入參數驗證失敗')
    expect(apiError.errors).toEqual([
      { field: 'username', message: '帳號不可為空白' },
      { field: 'password', message: '密碼不可為空白' },
    ])
    expect(apiError.traceId).toBe(traceId)
  })

  it('HTTP 200 但 status = "03"（業務規則錯誤）時，應拋出 ApiClientError 並保留 status、message 與 traceId', async () => {
    const traceId = 'trace-business-03'
    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.BUSINESS_ERROR,
          message: '帳號或密碼錯誤',
          data: null,
          errors: null,
          traceId,
        },
        200,
      ),
    )

    let caughtError: unknown
    try {
      await apiRequest('/api/auth/login', {
        method: 'POST',
        body: { username: 'admin', password: crypto.randomUUID() },
        skipCsrf: true,
      })
    } catch (error) {
      caughtError = error
    }

    expect(caughtError).toBeInstanceOf(ApiClientError)
    const apiError = caughtError as ApiClientError
    expect(apiError.httpStatus).toBe(200)
    expect(apiError.status).toBe('03')
    expect(apiError.message).toBe('帳號或密碼錯誤')
    expect(apiError.errors).toEqual([])
    expect(apiError.traceId).toBe(traceId)
  })

  it('HTTP 401 時應預設觸發 onUnauthorized 全域回呼並拋出 ApiClientError', async () => {
    const onUnauthorized = vi.fn<() => void>()
    registerUnauthorizedHandler(onUnauthorized)

    const traceId = 'trace-401-default'
    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.UNAUTHORIZED,
          message: '尚未登入或登入已過期',
          data: null,
          errors: null,
          traceId,
        },
        401,
      ),
    )

    let caughtError: unknown
    try {
      await apiClient.get('/api/protected/resource')
    } catch (error) {
      caughtError = error
    }

    expect(onUnauthorized).toHaveBeenCalledTimes(1)
    expect(caughtError).toBeInstanceOf(ApiClientError)
    const apiError = caughtError as ApiClientError
    expect(apiError.httpStatus).toBe(401)
    expect(apiError.status).toBe('401')
    expect(apiError.traceId).toBe(traceId)
  })

  it('HTTP 401 且設定 skipUnauthorizedHandler: true 時，不應觸發 onUnauthorized 但仍拋出 ApiClientError', async () => {
    const onUnauthorized = vi.fn<() => void>()
    registerUnauthorizedHandler(onUnauthorized)

    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.UNAUTHORIZED,
          message: '未登入',
          data: null,
          errors: null,
          traceId: 'trace-401-silent',
        },
        401,
      ),
    )

    await expect(
      apiClient.get('/api/auth/me', { skipUnauthorizedHandler: true }),
    ).rejects.toMatchObject({
      httpStatus: 401,
      status: '401',
      traceId: 'trace-401-silent',
    })

    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('HTTP 403 / 500 等非 2xx 回應時，應解析五欄位信封並拋出 ApiClientError', async () => {
    fetchMock.mockResolvedValueOnce(
      createJsonResponse(
        {
          status: API_STATUS.FORBIDDEN,
          message: '權限不足，無法執行此操作',
          data: null,
          errors: null,
          traceId: 'trace-403-denied',
        },
        403,
      ),
    )

    await expect(apiClient.get('/api/employees')).rejects.toMatchObject({
      httpStatus: 403,
      status: '403',
      message: '權限不足，無法執行此操作',
      traceId: 'trace-403-denied',
    })
  })
})
