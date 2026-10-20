import { useSyncExternalStore } from 'react'

/**
 * 极简 hash 路由。只有五个页面，犯不着引一个路由库。
 * 用 hash 而不是 history API：NanoHTTPD 那头不用为每个路径回落 index.html，刷新也不会 404。
 */
export const ROUTES = ['/', '/devices', '/traffic', '/sim', '/settings'] as const
export type Route = (typeof ROUTES)[number]

function parse(hash: string): Route {
  const path = hash.replace(/^#/, '').split('?')[0] || '/'
  return (ROUTES as readonly string[]).includes(path) ? (path as Route) : '/'
}

function subscribe(listener: () => void) {
  window.addEventListener('hashchange', listener)
  return () => window.removeEventListener('hashchange', listener)
}

export function useHashRoute(): Route {
  return useSyncExternalStore(
    subscribe,
    () => parse(window.location.hash),
    () => '/' as Route,
  )
}

export function navigate(route: Route) {
  if (parse(window.location.hash) === route) return
  window.location.hash = route
}

export const routeHref = (route: Route) => `#${route}`
