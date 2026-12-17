import { effectScope, nextTick, type EffectScope } from 'vue'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import { THEME_STORAGE_KEY, useTheme } from '../useTheme'

describe('深淺主題管理 Composable（src/composables/useTheme.ts）', () => {
  const activeScopes: EffectScope[] = []

  function createThemeInstance() {
    const scope = effectScope()
    activeScopes.push(scope)
    return scope.run(() => useTheme())!
  }

  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  afterEach(() => {
    while (activeScopes.length > 0) {
      activeScopes.pop()?.stop()
    }
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('預設應為淺色模式，呼叫 toggleDark 後應同步切換 html.dark 與 themeLabel', async () => {
    const { isDark, toggleDark, themeLabel } = createThemeInstance()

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

  it('多個 useTheme() 呼叫端應共享單一響應式狀態並同步更新', async () => {
    const callerA = createThemeInstance()
    const callerB = createThemeInstance()

    expect(callerA.isDark).toBe(callerB.isDark)
    expect(callerA.isDark.value).toBe(false)
    expect(callerB.isDark.value).toBe(false)

    callerA.toggleDark()
    await nextTick()

    expect(callerA.isDark.value).toBe(true)
    expect(callerB.isDark.value).toBe(true)
    expect(callerB.themeLabel.value).toBe('切換為淺色模式')

    callerB.toggleDark()
    await nextTick()

    expect(callerA.isDark.value).toBe(false)
    expect(callerB.isDark.value).toBe(false)
    expect(callerA.themeLabel.value).toBe('切換為深色模式')
  })
})
