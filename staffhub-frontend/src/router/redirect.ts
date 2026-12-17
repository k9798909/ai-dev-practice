/**
 * 基準虛擬原點，用於透過標準 URL 解析器驗證相對路徑是否會跳離本站（防止 Open Redirect）。
 */
const INTERNAL_ORIGIN = 'http://staffhub.internal'

/**
 * 檢查字串是否包含 ASCII 控制字元（0x00-0x1F 或 0x7F），防止換行或控制碼注入重導路徑。
 */
function hasControlCharacter(value: string): boolean {
  for (let index = 0; index < value.length; index += 1) {
    const code = value.charCodeAt(index)
    if (code <= 0x1f || code === 0x7f) {
      return true
    }
  }
  return false
}

/**
 * 驗證並淨化登入後重導向路徑，防止 Open Redirect 漏洞與登入頁無窮迴圈。
 * 僅允許單一 `/` 開頭的站內相對路徑，且排除 `//`、反斜線、控制字元與 `/login`。
 *
 * @param rawTarget 來自路由 query 或目前路徑的重導目標
 * @param fallback 驗證失敗時的預設回退路徑（預設為 `/`）
 * @returns 安全的站內相對路徑
 */
export function sanitizeRedirectPath(rawTarget: unknown, fallback = '/'): string {
  if (typeof rawTarget !== 'string') {
    return fallback
  }

  const trimmed = rawTarget.trim()
  if (!trimmed) {
    return fallback
  }

  // 僅允許單一 `/` 開頭的站內路徑；阻擋 `//evil.com`、反斜線規避及控制字元
  if (
    !trimmed.startsWith('/') ||
    trimmed.startsWith('//') ||
    trimmed.includes('\\') ||
    hasControlCharacter(trimmed)
  ) {
    return fallback
  }

  try {
    const parsed = new URL(trimmed, INTERNAL_ORIGIN)
    if (parsed.origin !== INTERNAL_ORIGIN) {
      return fallback
    }

    // 避免登入後或未授權時導回 /login 形成迴圈
    if (parsed.pathname === '/login' || parsed.pathname.startsWith('/login/')) {
      return fallback
    }

    return `${parsed.pathname}${parsed.search}${parsed.hash}`
  } catch {
    return fallback
  }
}
