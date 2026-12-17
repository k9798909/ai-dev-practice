import { createSharedComposable, useDark, useToggle } from '@vueuse/core'
import { computed } from 'vue'

/**
 * 全站深淺色主題儲存鍵（與 Element Plus html.dark 與 Tailwind dark variant 同步）。
 */
export const THEME_STORAGE_KEY = 'staffhub-theme'

/**
 * 全站主題模式管理 Composable（遵循 ADR-005）。
 * 以 @vueuse/core createSharedComposable 包裝 useDark，確保所有元件共享單一響應式狀態，
 * 自動同步 html.dark class 並持久化使用者偏好至 localStorage。
 */
export const useTheme = createSharedComposable(() => {
  const isDark = useDark({
    selector: 'html',
    attribute: 'class',
    valueDark: 'dark',
    valueLight: '',
    storageKey: THEME_STORAGE_KEY,
    initialValue: 'light',
  })

  const toggleDark = useToggle(isDark)
  const themeLabel = computed(() => (isDark.value ? '切換為淺色模式' : '切換為深色模式'))

  return {
    isDark,
    toggleDark,
    themeLabel,
  }
})
