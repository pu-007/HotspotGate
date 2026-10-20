import { useSyncExternalStore } from 'react'

/** 订阅媒体查询。用在必须由 JS 决定结构的地方（表格 vs 卡片、抽屉方向），纯样式差异仍交给 CSS。 */
export function useMediaQuery(query: string): boolean {
  return useSyncExternalStore(
    (listener) => {
      const media = window.matchMedia(query)
      media.addEventListener('change', listener)
      return () => media.removeEventListener('change', listener)
    },
    () => window.matchMedia(query).matches,
    () => false,
  )
}

export const useIsDesktop = () => useMediaQuery('(min-width: 1024px)')
export const useIsCompact = () => useMediaQuery('(max-width: 639px)')
