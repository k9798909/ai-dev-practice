import { nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import { THEME_STORAGE_KEY, useTheme } from '../useTheme'

describe('深淺主題管理 Composable（src/composables/useTheme.ts）', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  afterEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('預設應為淺色模式，呼叫 toggleDark 後應同步切換 html.dark 與 themeLabel', async () => {
    const { isDark, toggleDark, themeLabel } = useTheme()

    expect(isDark.value).toBe(false)
    expect(document.documentElement.classList.contains('dark')).toBe(false)
    expect(themeLabel.value).toBe('切換為深色模式')

    toggleDark()
    await nextTick()
    expect(isDark.value).toBe(true)
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark')
    expect(themeLabel.value).toBe('切換為淺色模式')

    toggleDark()
    await nextTick()
    expect(isDark.value).toBe(false)
    expect(document.documentElement.classList.contains('dark')).toBe(false)
  })
})
