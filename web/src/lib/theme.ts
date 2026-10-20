import { useSyncExternalStore } from 'react'

/**
 * 外观偏好：跟随系统 / 浅色 / 深色。
 *
 * 实际配色全由 CSS 决定（index.css 的 dark 变体）：
 * - 跟随系统 = html 上不挂 data-theme，交给 prefers-color-scheme；
 * - 手动选择 = 挂 data-theme，覆盖系统设置。
 * 这里只管记住选择、挂属性、同步浏览器顶栏颜色。
 * index.html 里有一段内联脚本在首帧前就把 data-theme 挂上，避免先闪一下浅色。
 */
export type ThemePreference = 'system' | 'light' | 'dark'

const STORAGE_KEY = 'hg-theme'
const listeners = new Set<() => void>()

function read(): ThemePreference {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    return value === 'light' || value === 'dark' ? value : 'system'
  } catch {
    return 'system'
  }
}

let current: ThemePreference = typeof window === 'undefined' ? 'system' : read()

function apply(preference: ThemePreference) {
  const root = document.documentElement
  if (preference === 'system') root.removeAttribute('data-theme')
  else root.setAttribute('data-theme', preference)

  // 手动选了就让两条 theme-color 都指向那一套，否则各回各的媒体查询
  const colors = { light: '#F2F5F7', dark: '#0A1116' }
  document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]').forEach((meta) => {
    const scheme = meta.media.includes('dark') ? 'dark' : 'light'
    meta.content = preference === 'system' ? colors[scheme] : colors[preference]
  })
}

export function setThemePreference(preference: ThemePreference) {
  current = preference
  try {
    if (preference === 'system') localStorage.removeItem(STORAGE_KEY)
    else localStorage.setItem(STORAGE_KEY, preference)
  } catch {
    // 隐私模式下 localStorage 可能不可写，本次会话内照样生效
  }
  apply(preference)
  listeners.forEach((listener) => listener())
}

export function initTheme() {
  apply(current)
}

export function useThemePreference(): ThemePreference {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => current,
    () => 'system',
  )
}
