import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'

import { useOverlayPaused } from '@/app/overlay'
import { useGateStream } from '@/hooks/useGateStream'
import type { GateState } from '@/lib/api'

interface GateContextValue {
  state: GateState | null
  error: string | null
  live: boolean
  refresh: (force?: boolean) => Promise<void>
  /**
   * 估算的手机当前时间。
   * 「3 小时前在线」这类相对时间要拿手机的时钟算：电脑和手机差几分钟很常见，
   * 直接用 Date.now() 会出现「-2 分钟前」或者刚离线就显示「5 分钟前」。
   */
  serverNow: () => number
  /** 后台开着登录保护（能退出登录） */
  authEnabled: boolean
  signOut: () => Promise<void>
  /** 打开设备详情抽屉，key 是 MAC（或读不到 MAC 时的 client.id） */
  openDevice: (key: string) => void
}

const GateContext = createContext<GateContextValue | null>(null)

export function useGate(): GateContextValue {
  const value = useContext(GateContext)
  if (!value) throw new Error('useGate 必须在 GateProvider 里用')
  return value
}

export function GateProvider({
  children,
  authEnabled,
  onUnauthorized,
  onSignOut,
  onOpenDevice,
}: {
  children: ReactNode
  authEnabled: boolean
  onUnauthorized: () => void
  onSignOut: () => Promise<void>
  onOpenDevice: (key: string) => void
}) {
  // 任一弹窗开着就暂停实时刷新，把主线程留给动画
  const paused = useOverlayPaused()
  const { state, error, live, refresh } = useGateStream(paused, { onUnauthorized })

  /*
   * 两端时钟差 = 帧里的采样时间 − 本机收到它的时间。
   * 做一下平滑：某一帧网络慢了几百毫秒，实时波形不该跟着整体挪一下；
   * 差得离谱（手机改了时间、刚连上）就直接采用新值。
   */
  const skew = useRef<number | null>(null)
  useEffect(() => {
    const capturedAt = state?.traffic.capturedAt ?? 0
    if (capturedAt <= 0) return
    const sample = capturedAt - Date.now()
    skew.current =
      skew.current === null || Math.abs(sample - skew.current) > 5000
        ? sample
        : skew.current + (sample - skew.current) * 0.15
  }, [state])
  const serverNow = useCallback(() => Date.now() + (skew.current ?? 0), [])

  const value = useMemo<GateContextValue>(
    () => ({
      state,
      error,
      live,
      refresh,
      serverNow,
      authEnabled: authEnabled || Boolean(state?.access.authEnabled),
      signOut: onSignOut,
      openDevice: onOpenDevice,
    }),
    [state, error, live, refresh, serverNow, authEnabled, onSignOut, onOpenDevice],
  )

  return <GateContext.Provider value={value}>{children}</GateContext.Provider>
}

/**
 * 秒针自己会走的运行时长。
 *
 * 服务端给的是采样那一刻的毫秒数，而状态几秒才推一次；直接渲染它，秒数就卡着两三秒跳一格。
 * 这里以收到的值为基准，本地每秒往前推，下一帧状态到了再校准回去——
 * 秒针连续走，长期又不会跟服务端漂开。
 */
export function useTickingUptime(value: number, stepMs = 1000): number {
  const [display, setDisplay] = useState(value)
  useEffect(() => {
    setDisplay(value)
    if (value <= 0) return
    const receivedAt = performance.now()
    const id = window.setInterval(() => setDisplay(value + (performance.now() - receivedAt)), stepMs)
    return () => window.clearInterval(id)
  }, [value, stepMs])
  return display
}

/** 每分钟刷新一次的「现在」，给相对时间用。 */
export function useMinuteNow(serverNow: () => number): number {
  const [now, setNow] = useState(serverNow)
  useEffect(() => {
    const id = window.setInterval(() => setNow(serverNow()), 30_000)
    return () => window.clearInterval(id)
  }, [serverNow])
  return now
}
