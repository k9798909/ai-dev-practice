import { API_STATUS, type ApiResponse, type FieldErrorDetail } from './types'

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
 * 收到 HTTP 401 或信封 status = "401" 時執行的全域未授權回呼。
 */
export type UnauthorizedHandler = () => void | Promise<void>

/**
 * API 請求選項設定。
 */
export interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE' | 'HEAD' | 'OPTIONS'
  body?: unknown
  headers?: Record<string, string>
  /** 設為 true 時，收到 401 不會觸發全域 onUnauthorized 回呼（供初始化靜默探測使用） */
  skipUnauthorizedHandler?: boolean
  /** 設為 true 時，跳過自動讀取與握手 CSRF Token */
  skipCsrf?: boolean
  signal?: AbortSignal
}

let unauthorizedHandler: UnauthorizedHandler | null = null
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
 * 確保瀏覽器已取得 XSRF-TOKEN Cookie；若尚未取得則自動呼叫 /api/auth/csrf 進行握手。
 *
 * @returns 最新的 XSRF-TOKEN 字串；若後端未下發則回傳 null
 */
async function ensureCsrfToken(): Promise<string | null> {
  const existingToken = readCookie(CSRF_COOKIE_NAME)
  if (existingToken) {
    return existingToken
  }

  if (!inFlightCsrfHandshake) {
    inFlightCsrfHandshake = fetch(CSRF_ENDPOINT, {
      method: 'GET',
      credentials: 'include',
      headers: {
        Accept: 'application/json',
      },
    })
      .then(() => undefined)
      .finally(() => {
        inFlightCsrfHandshake = null
      })
  }

  await inFlightCsrfHandshake
  return readCookie(CSRF_COOKIE_NAME)
}

/**
 * 檢查回傳 JSON 是否符合 ADR-003 的 ApiResponse 基本結構。
 *
 * @param payload 任意解析後的 JSON 值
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
 * 嘗試以 JSON 解析回應內容；若為非 JSON（如反向代理錯誤頁）則安全回傳 null。
 *
 * @param response Fetch Response 物件
 * @returns 解析後的 ApiResponse 或 null
 */
async function tryParseEnvelope<T>(response: Response): Promise<ApiResponse<T> | null> {
  try {
    const parsed: unknown = await response.json()
    return isApiResponseEnvelope<T>(parsed) ? parsed : null
  } catch {
    return null
  }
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
 * 發送統一格式 API 請求，自動處理同源憑證 Cookie、SPA CSRF 握手與 ADR-003 五欄位信封解包。
 *
 * @param url 請求路徑（如 /api/auth/me）
 * @param options 請求方法、內容與行為選項
 * @returns 成功時解包回傳 data（型別 T）
 * @throws {ApiClientError} 當 HTTP 非 2xx、業務狀態非 "00" 或連線異常時拋出
 */
export async function apiRequest<T>(url: string, options: ApiRequestOptions = {}): Promise<T> {
  const method = (options.method ?? 'GET').toUpperCase()
  const headers = new Headers(options.headers)

  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json')
  }

  let requestBody: string | undefined
  if (options.body !== undefined) {
    if (!headers.has('Content-Type')) {
      headers.set('Content-Type', 'application/json')
    }
    requestBody = JSON.stringify(options.body)
  }

  // 非安全方法自動攜帶 X-XSRF-TOKEN；若尚未擁有 Cookie 則先與後端握手取得
  if (!SAFE_HTTP_METHODS.has(method) && !options.skipCsrf) {
    const csrfToken = await ensureCsrfToken()
    if (csrfToken) {
      headers.set(CSRF_HEADER_NAME, csrfToken)
    }
  }

  let response: Response
  try {
    response = await fetch(url, {
      method,
      credentials: 'include',
      headers,
      body: requestBody,
      signal: options.signal,
    })
  } catch {
    throw new ApiClientError({
      httpStatus: 0,
      status: API_STATUS.INTERNAL_ERROR,
      message: '無法連線至伺服器，請確認網路狀態或稍後再試',
    })
  }

  const envelope = await tryParseEnvelope<T>(response)
  const traceId = envelope?.traceId || response.headers.get('X-Trace-Id') || ''

  // 未授權（HTTP 401 或信封 status = "401"）一律統一處理
  if (response.status === 401 || envelope?.status === API_STATUS.UNAUTHORIZED) {
    if (!options.skipUnauthorizedHandler) {
      notifyUnauthorized()
    }

    throw new ApiClientError({
      httpStatus: response.status,
      status: envelope?.status ?? API_STATUS.UNAUTHORIZED,
      message: envelope?.message ?? '尚未登入或登入已過期，請重新登入',
      errors: envelope?.errors ?? [],
      traceId,
    })
  }

  // 其他非 2xx（如 403 / 404 / 500）嘗試保留五欄位錯誤資訊後拋出
  if (!response.ok) {
    throw new ApiClientError({
      httpStatus: response.status,
      status: envelope?.status ?? String(response.status),
      message: envelope?.message ?? `系統請求失敗（HTTP ${response.status}）`,
      errors: envelope?.errors ?? [],
      traceId,
    })
  }

  // HTTP 2xx 但回應格式不符五欄位信封契約
  if (!envelope) {
    throw new ApiClientError({
      httpStatus: response.status,
      status: API_STATUS.INTERNAL_ERROR,
      message: '伺服器回應格式異常，請稍後再試',
      traceId,
    })
  }

  // HTTP 200 且業務狀態非 "00"（如 "01" / "02" / "03"）保留 errors 與 traceId 拋出
  if (envelope.status !== API_STATUS.SUCCESS) {
    throw new ApiClientError({
      httpStatus: response.status,
      status: envelope.status,
      message: envelope.message,
      errors: envelope.errors ?? [],
      traceId,
    })
  }

  return envelope.data as T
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
