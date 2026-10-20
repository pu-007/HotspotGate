import { useCallback, useEffect, useRef, useState } from 'react'

import { fetchState, normalizeState, UnauthorizedError, type GateState } from '@/lib/api'

interface StreamResult {
  state: GateState | null
  error: string | null
  /** SSE 是否正在正常推送。断了会自动降级成轮询，界面据此提示。 */
  live: boolean
  /** force=true 时无视暂停强制拉一次，用于保存后立刻回显。 */
  refresh: (force?: boolean) => Promise<void>
}

/** 多久没收到推送就认为 SSE 不好使了，转轮询兜底。 */
const STALE_TIMEOUT_MS = 9000
const POLL_INTERVAL_MS = 3000

/**
 * 订阅服务端的实时状态推送。
 *
 * 首选 SSE：网速这种一秒一变的读数靠轮询会明显发飘，而且轮询间隔越短越费电。
 *
 * 但页面**不能把开局押在 SSE 上**——挂载时先直接拉一次状态，首屏立刻有内容，
 * 不会因为 SSE 慢半拍或被中间层挡住就一直卡在骨架屏。
 * 再加一个看门狗：超过 STALE_TIMEOUT_MS 没收到帧就自动转轮询——
 * SSE 有时会「连上了但不吐数据」，这种情况 onerror 是抓不到的。
 */
export function useGateStream(
  paused = false,
  options: {
    /** false 时完全不发请求。未登录时用它把 SSE 和轮询彻底停掉，别刷一屏 401。 */
    enabled?: boolean
    /** 会话失效时回调，上层据此切回登录页。 */
    onUnauthorized?: () => void
  } = {},
): StreamResult {
  const { enabled = true, onUnauthorized } = options
  const onUnauthorizedRef = useRef(onUnauthorized)
  onUnauthorizedRef.current = onUnauthorized
  const [state, setState] = useState<GateState | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [live, setLive] = useState(false)

  const pollTimer = useRef<number | null>(null)
  const watchdog = useRef<number | null>(null)
  const lastFrameAt = useRef(0)

  // 弹窗打开期间照收帧、但不刷界面：一是省下重渲染让动画跑顺，
  // 二是用户正在编辑时，脚下的数字别乱跳
  const pausedRef = useRef(paused)
  pausedRef.current = paused

  /*
   * 推送间隔改了就重连一次 SSE。
   * 服务端的推送间隔是在连接建立时定下的，不重连的话新的「刷新间隔」要等到下次断线才生效。
   * 只认首个值之后的变化，首帧到达本身不触发重连。
   */
  const pushInterval = state?.settings.refreshIntervalMs ?? 0
  const knownInterval = useRef(0)
  const [generation, setGeneration] = useState(0)
  useEffect(() => {
    if (!pushInterval) return
    if (knownInterval.current && knownInterval.current !== pushInterval) {
      setGeneration((value) => value + 1)
    }
    knownInterval.current = pushInterval
  }, [pushInterval])

  const refresh = useCallback(async (force = false) => {
    // 暂停只针对后台的定时刷新；保存后的主动回显必须放行
    if (pausedRef.current && !force) return
    try {
      setState(await fetchState())
      setError(null)
    } catch (e) {
      if (e instanceof UnauthorizedError) {
        // 会话过期了。这不是「连不上」，别拿网络错误糊弄用户——直接回登录页
        onUnauthorizedRef.current?.()
        return
      }
      setError(e instanceof Error ? e.message : '无法连接到 HotspotGate')
    }
  }, [])

  useEffect(() => {
    if (!enabled) return
    let disposed = false
    let source: EventSource | null = null

    const startPolling = () => {
      if (pollTimer.current !== null) return
      pollTimer.current = window.setInterval(() => void refresh(), POLL_INTERVAL_MS)
    }

    const stopPolling = () => {
      if (pollTimer.current !== null) {
        window.clearInterval(pollTimer.current)
        pollTimer.current = null
      }
    }

    // 先拉一帧，首屏不等 SSE
    void refresh()

    try {
      source = new EventSource('/api/stream')

      source.onmessage = (event) => {
        if (disposed) return
        // 时间戳照记，否则暂停期间看门狗会误判成 SSE 挂了
        lastFrameAt.current = Date.now()
        setLive(true)
        stopPolling()
        if (pausedRef.current) return
        try {
          setState(normalizeState(JSON.parse(event.data)))
          setError(null)
        } catch {
          // 单帧解析失败不影响后续推送，跳过即可
        }
      }

      source.onerror = () => {
        if (disposed) return
        setLive(false)
        // EventSource 会自己重连；这段时间用轮询兜住，页面不至于停更
        startPolling()
      }
    } catch {
      startPolling()
    }

    watchdog.current = window.setInterval(() => {
      if (disposed) return
      const silentFor = Date.now() - lastFrameAt.current
      if (lastFrameAt.current === 0 || silentFor > STALE_TIMEOUT_MS) {
        setLive(false)
        startPolling()
      }
    }, STALE_TIMEOUT_MS)

    return () => {
      disposed = true
      source?.close()
      stopPolling()
      if (watchdog.current !== null) window.clearInterval(watchdog.current)
    }
  }, [refresh, enabled, generation])

  return { state, error, live, refresh }
}
