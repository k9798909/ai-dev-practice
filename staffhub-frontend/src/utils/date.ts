import dayjs from 'dayjs'

/**
 * 預設日期與時間顯示格式（對齊 ADR-004 與台灣企業內部系統慣例）。
 */
export const DATE_FORMAT = 'YYYY-MM-DD'
export const DATE_TIME_FORMAT = 'YYYY-MM-DD HH:mm:ss'

/**
 * 將日期字串或 Date 物件格式化為 YYYY-MM-DD；若為空值或無效日期則回傳 fallback。
 *
 * @param value 原始日期值（如後端回傳的 LocalDate / LocalDateTime 字串）
 * @param fallback 空值或無法解析時的替代顯示文字，預設為 "-"
 */
export function formatDate(value: string | Date | null | undefined, fallback = '-'): string {
  if (!value) {
    return fallback
  }

  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format(DATE_FORMAT) : fallback
}

/**
 * 將時間字串或 Date 物件格式化為 YYYY-MM-DD HH:mm:ss；若為空值或無效時間則回傳 fallback。
 *
 * @param value 原始時間值（如 lastLoginAt / createdAt）
 * @param fallback 空值或無法解析時的替代顯示文字，預設為 "-"
 */
export function formatDateTime(value: string | Date | null | undefined, fallback = '-'): string {
  if (!value) {
    return fallback
  }

  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.format(DATE_TIME_FORMAT) : fallback
}
