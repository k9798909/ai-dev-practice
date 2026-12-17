import {
  AxiosError,
  AxiosHeaders,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import {
  apiClient,
  ApiClientError,
  apiRequest,
  httpClient,
  readCookie,
  registerErrorNotifier,
  registerUnauthorizedHandler,
  shouldExposeTraceId,
} from '../client'
import { API_STATUS, type ApiResponse } from '../types'

/**
 * 清除目前 jsdom 環境中的 XSRF-TOKEN Cookie，避免測試案例互相干擾。
 */
function clearXsrfCookie(): void {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/'
}

/**
 * 建立模擬 Axios Response（對齊 ADR-003 五欄位信封與 X-Trace-Id 標頭）。
 */
function createAxiosResponse<T>(
  config: InternalAxiosRequestConfig,
  body: ApiResponse<T>,
  httpStatus = 200,
): AxiosResponse<ApiResponse<T>> {
  return {
    data: body,
    status: httpStatus,
    statusText: httpStatus === 200 ? 'OK' : 'Error',
    headers: AxiosHeaders.from({
      'Content-Type': 'application/json',
      'X-Trace-Id': body.traceId,
    }),
    config,
  }
}

/**
 * 建立帶 HTTP 錯誤回應的模擬 AxiosError（模擬 Axios 收到 401 / 403 / 500 行為）。
 */
function createHttpAxiosError<T>(
  config: InternalAxiosRequestConfig,
  body: ApiResponse<T>,
  httpStatus: number,
): AxiosError<ApiResponse<T>> {
  const response = createAxiosResponse(config, body, httpStatus)
  return new AxiosError(
    `Request failed with status code ${httpStatus}`,
    AxiosError.ERR_BAD_REQUEST,
    config,
    undefined,
    response,
  )
}

describe('統一 API Client（Axios 實作：src/api/client.ts）', () => {
  const originalAdapter = httpClient.defaults.adapter
  const adapterMock = vi.fn<(config: InternalAxiosRequestConfig) => Promise<AxiosResponse>>()

  beforeEach(() => {
    clearXsrfCookie()
    registerUnauthorizedHandler(null)
    registerErrorNotifier(null)
    adapterMock.mockReset()
    httpClient.defaults.adapter = adapterMock
  })

  afterEach(() => {
    clearXsrfCookie()
    registerUnauthorizedHandler(null)
    registerErrorNotifier(null)
    httpClient.defaults.adapter = originalAdapter
  })

  it('GET 請求應固定帶 withCredentials: true、Accept 與 params，且成功時（200 / "00"）直接解包 data', async () => {
    const traceId = 'trace-get-001'
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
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

    const result = await apiClient.get<{ id: number; username: string }>('/api/auth/me', {
      params: { includeRoles: true },
    })

    expect(result).toEqual({ id: 7, username: 'alice' })
    expect(adapterMock).toHaveBeenCalledTimes(1)

    const config = adapterMock.mock.calls[0]![0]
    expect(config.url).toBe('/api/auth/me')
    expect(config.method?.toUpperCase()).toBe('GET')
    expect(config.withCredentials).toBe(true)
    expect(config.params).toEqual({ includeRoles: true })

    const headers = AxiosHeaders.from(config.headers)
    expect(headers.get('Accept')).toBe('application/json')
    expect(headers.get('X-XSRF-TOKEN')).toBeUndefined()
  })

  it('非安全方法在已有 XSRF-TOKEN Cookie 時，應正確 URL decode 並帶入 X-XSRF-TOKEN Header（不重複握手）', async () => {
    const rawToken = 'csrf-token/with+special=chars'
    document.cookie = 'OTHER=1; path=/'
    document.cookie = `XSRF-TOKEN=${encodeURIComponent(rawToken)}; path=/`

    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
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
    expect(adapterMock).toHaveBeenCalledTimes(1)

    const config = adapterMock.mock.calls[0]![0]
    expect(config.url).toBe('/api/auth/logout')
    expect(config.withCredentials).toBe(true)

    const headers = AxiosHeaders.from(config.headers)
    expect(headers.get('X-XSRF-TOKEN')).toBe(rawToken)
    expect(headers.get('Accept')).toBe('application/json')
  })

  it('非安全方法若尚無 XSRF-TOKEN Cookie，應先自動打 GET /api/auth/csrf 握手後再帶上 X-XSRF-TOKEN', async () => {
    const issuedToken = `csrf-${crypto.randomUUID()}`

    adapterMock
      .mockImplementationOnce(async (config) => {
        document.cookie = `XSRF-TOKEN=${encodeURIComponent(issuedToken)}; path=/`
        return createAxiosResponse(
          config,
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
      .mockImplementationOnce(async (config) =>
        createAxiosResponse(
          config,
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
    expect(adapterMock).toHaveBeenCalledTimes(2)

    const csrfConfig = adapterMock.mock.calls[0]![0]
    expect(csrfConfig.url).toBe('/api/auth/csrf')
    expect(csrfConfig.method?.toUpperCase()).toBe('GET')
    expect(csrfConfig.withCredentials).toBe(true)

    const loginConfig = adapterMock.mock.calls[1]![0]
    expect(loginConfig.url).toBe('/api/auth/login')
    expect(loginConfig.method?.toUpperCase()).toBe('POST')
    expect(loginConfig.withCredentials).toBe(true)
    expect(AxiosHeaders.from(loginConfig.headers).get('X-XSRF-TOKEN')).toBe(issuedToken)
  })

  it('HTTP 200 但 status = "02"（輸入參數驗證失敗）時，應拋出 ApiClientError 並完整保留 errors 與 traceId', async () => {
    const traceId = 'trace-validation-02'
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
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
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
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
    adapterMock.mockImplementationOnce(async (config) => {
      throw createHttpAxiosError(
        config,
        {
          status: API_STATUS.UNAUTHORIZED,
          message: '尚未登入或登入已過期',
          data: null,
          errors: null,
          traceId,
        },
        401,
      )
    })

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

    adapterMock.mockImplementationOnce(async (config) => {
      throw createHttpAxiosError(
        config,
        {
          status: API_STATUS.UNAUTHORIZED,
          message: '未登入',
          data: null,
          errors: null,
          traceId: 'trace-401-silent',
        },
        401,
      )
    })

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
    adapterMock.mockImplementationOnce(async (config) => {
      throw createHttpAxiosError(
        config,
        {
          status: API_STATUS.FORBIDDEN,
          message: '權限不足，無法執行此操作',
          data: null,
          errors: null,
          traceId: 'trace-403-denied',
        },
        403,
      )
    })

    await expect(apiClient.get('/api/employees')).rejects.toMatchObject({
      httpStatus: 403,
      status: '403',
      message: '權限不足，無法執行此操作',
      traceId: 'trace-403-denied',
    })
  })

  it('請求逾時（ECONNABORTED）與網路異常時，應轉譯為 httpStatus = 0 的友善 ApiClientError', async () => {
    adapterMock.mockImplementationOnce(async (config) => {
      throw new AxiosError('timeout of 15000ms exceeded', 'ECONNABORTED', config)
    })

    await expect(apiClient.get('/api/employees')).rejects.toMatchObject({
      httpStatus: 0,
      status: '500',
      message: '請求逾時，請稍後再試',
    })

    adapterMock.mockImplementationOnce(async (config) => {
      throw new AxiosError('Network Error', AxiosError.ERR_NETWORK, config)
    })

    await expect(apiClient.get('/api/employees')).rejects.toMatchObject({
      httpStatus: 0,
      status: '500',
      message: '無法連線至伺服器，請確認網路狀態或稍後再試',
    })
  })

  it('全域錯誤通知應對 "03" 與 403/500 自動觸發，但對 "02" 欄位錯、401 與 silentError: true 保持靜音', async () => {
    const errorNotifier = vi.fn<(error: ApiClientError) => void>()
    const onUnauthorized = vi.fn<() => void>()
    registerErrorNotifier(errorNotifier)
    registerUnauthorizedHandler(onUnauthorized)

    // 1. "03" 業務錯（未靜音）應觸發全域錯誤通知
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
        {
          status: API_STATUS.BUSINESS_ERROR,
          message: '部門下仍有在職員工，無法停用',
          data: null,
          errors: null,
          traceId: 'trace-notify-03',
        },
        200,
      ),
    )
    await expect(apiClient.delete('/api/departments/1', { skipCsrf: true })).rejects.toBeInstanceOf(
      ApiClientError,
    )
    expect(errorNotifier).toHaveBeenCalledTimes(1)
    expect(errorNotifier.mock.calls[0]![0].message).toBe('部門下仍有在職員工，無法停用')

    // 2. silentError: true 不觸發全域錯誤通知
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
        {
          status: API_STATUS.BUSINESS_ERROR,
          message: '帳號或密碼錯誤',
          data: null,
          errors: null,
          traceId: 'trace-silent-03',
        },
        200,
      ),
    )
    await expect(
      apiClient.post('/api/auth/login', {}, { skipCsrf: true, silentError: true }),
    ).rejects.toBeInstanceOf(ApiClientError)
    expect(errorNotifier).toHaveBeenCalledTimes(1)

    // 3. "02" 具欄位錯誤明細不觸發全域 Toast（交由表單欄位顯示）
    adapterMock.mockImplementationOnce(async (config) =>
      createAxiosResponse(
        config,
        {
          status: API_STATUS.VALIDATION_ERROR,
          message: '輸入參數驗證失敗',
          data: null,
          errors: [{ field: 'username', message: '帳號不可為空白' }],
          traceId: 'trace-silent-02',
        },
        200,
      ),
    )
    await expect(
      apiClient.post('/api/auth/login', {}, { skipCsrf: true }),
    ).rejects.toBeInstanceOf(ApiClientError)
    expect(errorNotifier).toHaveBeenCalledTimes(1)

    // 4. 401 僅觸發 onUnauthorized，不重複觸發 errorNotifier
    adapterMock.mockImplementationOnce(async (config) => {
      throw createHttpAxiosError(
        config,
        {
          status: API_STATUS.UNAUTHORIZED,
          message: '登入已過期',
          data: null,
          errors: null,
          traceId: 'trace-401-only',
        },
        401,
      )
    })
    await expect(apiClient.get('/api/protected')).rejects.toBeInstanceOf(ApiClientError)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
    expect(errorNotifier).toHaveBeenCalledTimes(1)
  })

  it('shouldExposeTraceId 應對業務／輸入錯誤（01/02/03）與無 traceId 回傳 false，對系統／權限錯誤（403/404/500）回傳 true', () => {
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 200,
          status: API_STATUS.NOT_FOUND,
          message: '查無資料',
          traceId: 'trace-01',
        }),
      ),
    ).toBe(false)
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 200,
          status: API_STATUS.VALIDATION_ERROR,
          message: '參數驗證失敗',
          traceId: 'trace-02',
        }),
      ),
    ).toBe(false)
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 200,
          status: API_STATUS.BUSINESS_ERROR,
          message: '帳號或密碼錯誤',
          traceId: 'trace-03',
        }),
      ),
    ).toBe(false)
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 500,
          status: API_STATUS.INTERNAL_ERROR,
          message: '系統未預期錯誤',
          traceId: '',
        }),
      ),
    ).toBe(false)
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 500,
          status: API_STATUS.INTERNAL_ERROR,
          message: '系統未預期錯誤',
          traceId: 'trace-500',
        }),
      ),
    ).toBe(true)
    expect(
      shouldExposeTraceId(
        new ApiClientError({
          httpStatus: 403,
          status: API_STATUS.FORBIDDEN,
          message: '權限不足',
          traceId: 'trace-403',
        }),
      ),
    ).toBe(true)
  })
})
