import axios, {
  AxiosHeaders,
  type AxiosError,
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'

import { API_STATUS, type ApiResponse, type FieldErrorDetail } from './types'

declare module 'axios' {
  export interface AxiosRequestConfig {
    /** 設為 true 時，收到 401 不會觸發全域 onUnauthorized 回呼（供初始化靜默探測使用） */
    skipUnauthorizedHandler?: boolean
    /** 設為 true 時，跳過自動讀取與握手 CSRF Token */
    skipCsrf?: boolean
    /** 設為 true 時，不自動觸發全域錯誤提示 Toast（供表單以頁內 Alert 自行呈現時使用） */
    silentError?: boolean
  }
}

/**
 * 安全 HTTP 方法集合（不改變伺服器狀態，無須附加 CSRF Token）。
 */
const SAFE_HTTP_METHODS = new Set(['GET', 'HEAD', 'OPTIONS', 'TRACE'])

/**
 * Spring Security SPA CSRF Cookie 與對應請求標頭名稱（遵循 ADR-002）。
 */
const CSRF_COOKIE_NAME = 'XSRF-TOKEN'
const CSRF_HEADER_NAME = 'X-XSRF-TOKEN'
const CSRF_ENDPOINT = '/api/auth/csrf'

/**
 * 預設請求逾時時間（毫秒）。
 */
const DEFAULT_TIMEOUT_MS = 15_000

/**
 * 統一 API Client 錯誤類別，封裝 HTTP 狀態碼與 ADR-003 五欄位錯誤資訊。
 */
export class ApiClientError extends Error {
  readonly httpStatus: number
  readonly status: string
  readonly errors: FieldErrorDetail[]
  readonly traceId: string

  constructor(params: {
    httpStatus: number
    status: string
    message: string
    errors?: FieldErrorDetail[] | null
    traceId?: string
  }) {
    super(params.message)
    this.name = 'ApiClientError'
    this.httpStatus = params.httpStatus
    this.status = params.status
    this.errors = params.errors ?? []
    this.traceId = params.traceId ?? ''
  }
}

/**
 * 預期內業務／輸入層錯誤狀態碼（查無資料 "01"、參數驗證 "02"、業務規則 "03"）。
 * 此類錯誤屬正常業務提示，UI 僅呈現友善訊息，不對使用者暴露技術性追蹤碼（原始 traceId 仍保留於 ApiClientError 與網路層供除錯）。
 */
const BUSINESS_ERROR_STATUSES: ReadonlySet<string> = new Set([
  API_STATUS.NOT_FOUND,
  API_STATUS.VALIDATION_ERROR,
  API_STATUS.BUSINESS_ERROR,
])

/**
 * 判斷錯誤是否需於 UI 呈現追蹤碼（僅系統／權限／路由等非業務預期錯誤顯示）。
 *
 * @param error 統一 API Client 錯誤物件
 * @returns 是否應向使用者顯示 traceId
 */
export function shouldExposeTraceId(error: ApiClientError): boolean {
  return Boolean(error.traceId) && !BUSINESS_ERROR_STATUSES.has(error.status)
}

/**
 * 收到 HTTP 401 或信封 status = "401" 時執行的全域未授權回呼。
 */
export type UnauthorizedHandler = () => void | Promise<void>

/**
 * 收到非 401 / 非 "02" 欄位錯誤時執行的全域錯誤提示回呼（如綁定 Element Plus ElMessage.error）。
 */
export type ErrorNotifier = (error: ApiClientError) => void

/**
 * API 請求選項設定。
 */
export interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE' | 'HEAD' | 'OPTIONS'
  body?: unknown
  params?: Record<string, unknown>
  headers?: Record<string, string>
  timeout?: number
  /** 設為 true 時，收到 401 不會觸發全域 onUnauthorized 回呼（供初始化靜默探測使用） */
  skipUnauthorizedHandler?: boolean
  /** 設為 true 時，跳過自動讀取與握手 CSRF Token */
  skipCsrf?: boolean
  /** 設為 true 時，不觸發全域錯誤提示 Toast */
  silentError?: boolean
  signal?: AbortSignal
}

let unauthorizedHandler: UnauthorizedHandler | null = null
let errorNotifier: ErrorNotifier | null = null
let inFlightCsrfHandshake: Promise<void> | null = null

/**
 * 註冊全域 401 未授權回呼（傳入 null 可清除，方便測試環境隔離）。
 *
 * @param handler 收到未授權回應時要執行的處理函式
 */
export function registerUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler
}

/**
 * 註冊全域錯誤提示回呼（如 ElMessage.error；傳入 null 可清除，方便測試環境隔離）。
 *
 * @param notifier 收到需全域提示之 ApiClientError 時要執行的通知函式
 */
export function registerErrorNotifier(notifier: ErrorNotifier | null): void {
  errorNotifier = notifier
}

/**
 * 從瀏覽器 document.cookie 精準解析並解碼指定名稱的 Cookie 值。
 *
 * @param name Cookie 名稱
 * @returns 解碼後的 Cookie 值；若不存在則回傳 null
 */
export function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null
  }

  const pairs = document.cookie.split(';')
  for (const pair of pairs) {
    const separatorIndex = pair.indexOf('=')
    if (separatorIndex === -1) {
      continue
    }

    const cookieName = pair.slice(0, separatorIndex).trim()
    if (cookieName !== name) {
      continue
    }

    const rawValue = pair.slice(separatorIndex + 1).trim()
    try {
      return decodeURIComponent(rawValue)
    } catch {
      // 若 Cookie 值含非標準百分比編碼，保留原始字串避免解碼例外中斷請求
      return rawValue
    }
  }

  return null
}

/**
 * 檢查回傳資料是否符合 ADR-003 的 ApiResponse 基本結構。
 *
 * @param payload 任意回應資料
 * @returns 是否為合法的 ApiResponse 信封物件
 */
function isApiResponseEnvelope<T>(payload: unknown): payload is ApiResponse<T> {
  if (typeof payload !== 'object' || payload === null) {
    return false
  }

  const candidate = payload as Record<string, unknown>
  return typeof candidate.status === 'string' && typeof candidate.message === 'string'
}

/**
 * 從 Axios 回應標頭讀取 X-Trace-Id（大小寫不敏感）。
 */
function extractTraceIdHeader(response?: AxiosResponse): string {
  if (!response?.headers) {
    return ''
  }

  const headers = AxiosHeaders.from(response.headers as Record<string, string>)
  const value = headers.get('X-Trace-Id')
  return typeof value === 'string' ? value : ''
}

/**
 * 觸發已註冊的全域 401 處理器，並吞除回呼內未預期例外以避免遮蔽原始 ApiClientError。
 */
function notifyUnauthorized(): void {
  if (!unauthorizedHandler) {
    return
  }

  void Promise.resolve(unauthorizedHandler()).catch(() => {
    // 保留呼叫端收到原始 ApiClientError，不讓回呼異常蓋過 API 錯誤
  })
}

/**
 * 觸發已註冊的全域錯誤提示（如 Toast），並吞除通知器內部異常以避免蓋過原始錯誤。
 */
function notifyError(error: ApiClientError, silentError?: boolean): void {
  if (silentError || !errorNotifier) {
    return
  }

  try {
    errorNotifier(error)
  } catch {
    // 確保通知 UI 失敗不會覆蓋呼叫端取得的 ApiClientError
  }
}

/**
 * 共用 Axios 實例：集中設定同源憑證（withCredentials）、CSRF Cookie/Header 映射與預設超時。
 */
export const httpClient: AxiosInstance = axios.create({
  withCredentials: true,
  timeout: DEFAULT_TIMEOUT_MS,
  xsrfCookieName: CSRF_COOKIE_NAME,
  xsrfHeaderName: CSRF_HEADER_NAME,
  headers: {
    Accept: 'application/json',
  },
})

/**
 * 確保瀏覽器已取得 XSRF-TOKEN Cookie；若尚未取得則自動呼叫 /api/auth/csrf 進行握手（含併發去重）。
 *
 * @returns 最新的 XSRF-TOKEN 字串；若後端未下發則回傳 null
 */
async function ensureCsrfToken(): Promise<string | null> {
  const existingToken = readCookie(CSRF_COOKIE_NAME)
  if (existingToken) {
    return existingToken
  }

  if (!inFlightCsrfHandshake) {
    inFlightCsrfHandshake = httpClient
      .get<ApiResponse<null>>(CSRF_ENDPOINT, {
        skipCsrf: true,
        skipUnauthorizedHandler: true,
      })
      .then(() => undefined)
      .catch(() => undefined)
      .finally(() => {
        inFlightCsrfHandshake = null
      })
  }

  await inFlightCsrfHandshake
  return readCookie(CSRF_COOKIE_NAME)
}

/**
 * Request 攔截器：
 * 對非安全 HTTP 方法自動確保瀏覽器已有 XSRF-TOKEN（缺失時先向後端握手）並顯式帶入 X-XSRF-TOKEN Header。
 */
httpClient.interceptors.request.use(async (config: InternalAxiosRequestConfig) => {
  const method = (config.method ?? 'GET').toUpperCase()
  const headers = AxiosHeaders.from(config.headers)

  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json')
  }

  if (!SAFE_HTTP_METHODS.has(method) && !config.skipCsrf) {
    const csrfToken = await ensureCsrfToken()
    if (csrfToken) {
      headers.set(CSRF_HEADER_NAME, csrfToken)
    }
  }

  config.headers = headers
  return config
})

/**
 * Response 攔截器：
 * 統一驗證 ADR-003 五欄位 ApiResponse 信封、轉譯業務／系統錯誤為 ApiClientError，並處理全域 401 回呼。
 */
async function parseJsonFromBlob(data: unknown, contentTypeHeader?: unknown): Promise<unknown> {
  if (!(data instanceof Blob)) {
    return data
  }
  const contentType = typeof contentTypeHeader === 'string' ? contentTypeHeader.toLowerCase() : ''
  const blobType = (data.type || '').toLowerCase()
  if (!contentType.includes('application/json') && !blobType.includes('application/json')) {
    return data
  }
  try {
    const text = await data.text()
    return JSON.parse(text) as unknown
  } catch {
    return data
  }
}

httpClient.interceptors.response.use(
  async (response: AxiosResponse<unknown>) => {
    let payload: unknown = response.data
    if (response.config.responseType === 'blob') {
      payload = await parseJsonFromBlob(response.data, response.headers['content-type'])
      // 合法二進位檔案回應直接放行
      if (payload instanceof Blob) {
        return response
      }
      // 若後端回傳 HTTP 200 + JSON 信封（例如 ADR-003 參數驗證 "02"／業務錯誤 "03"），走回統一信封解包與錯誤轉譯
      response.data = payload
    }

    const envelope = isApiResponseEnvelope<unknown>(payload) ? payload : null
    const traceId = envelope?.traceId || extractTraceIdHeader(response)

    if (!envelope) {
      const formatError = new ApiClientError({
        httpStatus: response.status,
        status: API_STATUS.INTERNAL_ERROR,
        message: '伺服器回應格式異常，請稍後再試',
        traceId,
      })
      notifyError(formatError, response.config.silentError)
      return Promise.reject(formatError)
    }

    // 若後端於信封中回傳 "401" 狀態碼，比照 HTTP 401 統一處理
    if (envelope.status === API_STATUS.UNAUTHORIZED) {
      if (!response.config.skipUnauthorizedHandler) {
        notifyUnauthorized()
      }

      return Promise.reject(
        new ApiClientError({
          httpStatus: response.status,
          status: envelope.status,
          message: envelope.message || '尚未登入或登入已過期，請重新登入',
          errors: envelope.errors ?? [],
          traceId,
        }),
      )
    }

    // HTTP 200 且業務狀態非 "00"（如 "01" / "02" / "03"）保留 errors 與 traceId 拋出
    if (envelope.status !== API_STATUS.SUCCESS) {
      const businessError = new ApiClientError({
        httpStatus: response.status,
        status: envelope.status,
        message: envelope.message,
        errors: envelope.errors ?? [],
        traceId,
      })
      // "02" 具欄位錯誤明細時交由表單 Composable 映射至欄位紅字，其餘業務錯依全域設定自動 Toast
      const isFieldValidationError =
        envelope.status === API_STATUS.VALIDATION_ERROR && businessError.errors.length > 0
      if (!isFieldValidationError) {
        notifyError(businessError, response.config.silentError)
      }
      return Promise.reject(businessError)
    }

    return response
  },
  (error: unknown) => {
    if (error instanceof ApiClientError) {
      return Promise.reject(error)
    }

    if (axios.isAxiosError(error)) {
      return toApiClientError(error).then((apiError) => Promise.reject(apiError))
    }

    return Promise.reject(
      new ApiClientError({
        httpStatus: 0,
        status: API_STATUS.INTERNAL_ERROR,
        message: '系統發生未預期錯誤，請稍後再試',
      }),
    )
  },
)

/**
 * 將 AxiosError（含 HTTP 401/403/404/500、Blob 錯誤信封、超時與網路異常）轉譯為統一的 ApiClientError。
 */
async function toApiClientError(error: AxiosError<unknown>): Promise<ApiClientError> {
  const response = error.response

  // 網路異常或請求逾時（未收到伺服器 HTTP 回應）
  if (!response) {
    const isTimeout = error.code === 'ECONNABORTED'
    const networkError = new ApiClientError({
      httpStatus: 0,
      status: API_STATUS.INTERNAL_ERROR,
      message: isTimeout ? '請求逾時，請稍後再試' : '無法連線至伺服器，請確認網路狀態或稍後再試',
    })
    notifyError(networkError, error.config?.silentError)
    return networkError
  }

  const parsedData = await parseJsonFromBlob(response.data, response.headers['content-type'])
  const envelope = isApiResponseEnvelope<unknown>(parsedData) ? parsedData : null
  const traceId = envelope?.traceId || extractTraceIdHeader(response)

  // 未授權（HTTP 401 或信封 status = "401"）一律統一處理
  if (response.status === 401 || envelope?.status === API_STATUS.UNAUTHORIZED) {
    if (!error.config?.skipUnauthorizedHandler) {
      notifyUnauthorized()
    }

    return new ApiClientError({
      httpStatus: response.status,
      status: envelope?.status ?? API_STATUS.UNAUTHORIZED,
      message: envelope?.message ?? '尚未登入或登入已過期，請重新登入',
      errors: envelope?.errors ?? [],
      traceId,
    })
  }

  const httpError = new ApiClientError({
    httpStatus: response.status,
    status: envelope?.status ?? String(response.status),
    message: envelope?.message ?? `系統請求失敗（HTTP ${response.status}）`,
    errors: envelope?.errors ?? [],
    traceId,
  })
  notifyError(httpError, error.config?.silentError)
  return httpError
}

/**
 * 發送統一格式 API 請求，透過共用 Axios 實例自動處理 Cookie 憑證、SPA CSRF 與五欄位信封解包。
 *
 * @param url 請求路徑（如 /api/auth/me）
 * @param options 請求方法、參數、內容與行為選項
 * @returns 成功時解包回傳 data（型別 T）
 * @throws {ApiClientError} 當 HTTP 非 2xx、業務狀態非 "00" 或連線異常時拋出
 */
export async function apiRequest<T>(url: string, options: ApiRequestOptions = {}): Promise<T> {
  const response = await httpClient.request<ApiResponse<T>>({
    url,
    method: options.method ?? 'GET',
    data: options.body,
    params: options.params,
    headers: options.headers,
    timeout: options.timeout,
    skipUnauthorizedHandler: options.skipUnauthorizedHandler,
    skipCsrf: options.skipCsrf,
    silentError: options.silentError,
    signal: options.signal,
  })

  return response.data.data as T
}

/**
 * 發送二進位檔案下載請求（如 CSV 匯出），沿用共用 Axios 實例處理憑證、401 與錯誤攔截。
 */
export async function apiDownloadBlob(
  url: string,
  options: Omit<ApiRequestOptions, 'method' | 'body'> = {},
): Promise<{ blob: Blob; contentDisposition: string }> {
  const response = await httpClient.request<Blob>({
    url,
    method: 'GET',
    params: options.params,
    headers: options.headers,
    timeout: options.timeout,
    skipUnauthorizedHandler: options.skipUnauthorizedHandler,
    skipCsrf: options.skipCsrf,
    silentError: options.silentError,
    signal: options.signal,
    responseType: 'blob',
  })

  const disposition = response.headers['content-disposition']
  return {
    blob: response.data,
    contentDisposition: typeof disposition === 'string' ? disposition : '',
  }
}

/**
 * 常用 HTTP 方法語意化封裝，供各功能模組 API 層複用。
 */
export const apiClient = {
  get<T>(url: string, options?: Omit<ApiRequestOptions, 'method' | 'body'>): Promise<T> {
    return apiRequest<T>(url, { ...options, method: 'GET' })
  },
  post<T>(
    url: string,
    body?: unknown,
    options?: Omit<ApiRequestOptions, 'method' | 'body'>,
  ): Promise<T> {
    return apiRequest<T>(url, { ...options, method: 'POST', body })
  },
  put<T>(
    url: string,
    body?: unknown,
    options?: Omit<ApiRequestOptions, 'method' | 'body'>,
  ): Promise<T> {
    return apiRequest<T>(url, { ...options, method: 'PUT', body })
  },
  patch<T>(
    url: string,
    body?: unknown,
    options?: Omit<ApiRequestOptions, 'method' | 'body'>,
  ): Promise<T> {
    return apiRequest<T>(url, { ...options, method: 'PATCH', body })
  },
  delete<T>(url: string, options?: Omit<ApiRequestOptions, 'method' | 'body'>): Promise<T> {
    return apiRequest<T>(url, { ...options, method: 'DELETE' })
  },
}
