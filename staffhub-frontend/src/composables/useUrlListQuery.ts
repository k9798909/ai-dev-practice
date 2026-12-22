import { reactive, ref, type UnwrapNestedRefs } from 'vue'
import { useRoute, useRouter, type LocationQuery, type LocationQueryRaw } from 'vue-router'

export interface UseUrlListQueryOptions<T extends Record<string, string | undefined>> {
  /** 篩選欄位預設值（亦決定哪些 query key 會被同步） */
  defaults: T
  /** 預設頁碼（預設 1） */
  defaultPage?: number
  /** 預設每頁筆數（預設 20） */
  defaultSize?: number
  /** 每頁筆數上限（預設 100） */
  maxSize?: number
}

function readSingleQueryValue(value: LocationQuery[string] | undefined): string | undefined {
  if (Array.isArray(value)) {
    const first = value[0]
    return typeof first === 'string' && first.trim() !== '' ? first.trim() : undefined
  }
  return typeof value === 'string' && value.trim() !== '' ? value.trim() : undefined
}

function parsePositiveInt(raw: string | undefined, fallback: number, max?: number): number {
  if (!raw || !/^\d+$/.test(raw)) {
    return fallback
  }
  const parsed = Number.parseInt(raw, 10)
  if (!Number.isFinite(parsed) || parsed < 1) {
    return fallback
  }
  if (max !== undefined && parsed > max) {
    return max
  }
  return parsed
}

/**
 * 將列表頁的篩選條件、頁碼與每頁筆數同步至 URL query（使用 `router.replace` 不污染瀏覽器歷史）。
 *
 * - 空字串、`undefined` 與預設值（例如 `page=1`、`size=20`）會自動從 URL 省略，保持網址乾淨。
 * - 非法 `page`／`size`（如 `-1`、`abc`、`9999`）會安全回退至預設值或夾限至 `maxSize`。
 */
export function useUrlListQuery<T extends Record<string, string | undefined>>(
  options: UseUrlListQueryOptions<T>,
) {
  const route = useRoute()
  const router = useRouter()

  const defaultPage = options.defaultPage ?? 1
  const defaultSize = options.defaultSize ?? 20
  const maxSize = options.maxSize ?? 100

  const initialFilters = {} as T
  const currentQuery = route?.query ?? {}
  for (const key of Object.keys(options.defaults) as Array<keyof T>) {
    const raw = readSingleQueryValue(currentQuery[String(key)])
    initialFilters[key] = (raw !== undefined ? raw : options.defaults[key]) as T[keyof T]
  }

  const filters = reactive<T>({ ...initialFilters }) as UnwrapNestedRefs<T>
  const page = ref(parsePositiveInt(readSingleQueryValue(currentQuery.page), defaultPage))
  const size = ref(parsePositiveInt(readSingleQueryValue(currentQuery.size), defaultSize, maxSize))

  async function syncToUrl(): Promise<void> {
    if (!router) {
      return
    }
    const nextQuery: LocationQueryRaw = {}

    for (const key of Object.keys(options.defaults) as Array<keyof T>) {
      const value = (filters as Record<string, string | undefined>)[String(key)]
      const normalized = typeof value === 'string' ? value.trim() : value
      const fallback = options.defaults[key]
      if (normalized && normalized !== fallback) {
        nextQuery[String(key)] = normalized
      }
    }

    if (page.value !== defaultPage) {
      nextQuery.page = String(page.value)
    }
    if (size.value !== defaultSize) {
      nextQuery.size = String(size.value)
    }

    await router.replace({ query: nextQuery })
  }

  async function resetFilters(): Promise<void> {
    for (const key of Object.keys(options.defaults) as Array<keyof T>) {
      ;(filters as Record<string, string | undefined>)[String(key)] = options.defaults[key]
    }
    page.value = defaultPage
    await syncToUrl()
  }

  return {
    filters,
    page,
    size,
    syncToUrl,
    resetFilters,
  }
}
