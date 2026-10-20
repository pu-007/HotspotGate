import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * 带内存缓存的拉取。
 *
 * 历史曲线、设备档案这类数据变化慢，但页面切来切去会反复挂载：
 * 每次都从骨架屏开始转圈很难看。这里先把上次的结果立刻画出来，再在后台悄悄刷新。
 * 修改类操作成功后调 invalidate(prefix)，相关的图和列表马上重拉。
 */

const cache = new Map<string, unknown>()
const listeners = new Set<(key: string) => void>()

/** 让 key 以 prefix 开头的数据重拉。旧数据先留着照常显示，新结果到了再换，界面不闪。 */
export function invalidate(prefix: string) {
  listeners.forEach((listener) => listener(prefix))
}

export function useCachedFetch<T>(
  key: string | null,
  fetcher: (signal: AbortSignal) => Promise<T>,
  options: { refreshMs?: number } = {},
): { data: T | undefined; loading: boolean; error: string | null; reload: () => void } {
  const { refreshMs } = options
  const [data, setData] = useState<T | undefined>(() =>
    key ? (cache.get(key) as T | undefined) : undefined,
  )
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const fetcherRef = useRef(fetcher)
  fetcherRef.current = fetcher
  const [nonce, setNonce] = useState(0)

  const reload = useCallback(() => setNonce((value) => value + 1), [])

  // key 变了先把缓存里的拿出来顶上，没有就清空，别让上一个 key 的数据串台
  const [shownKey, setShownKey] = useState(key)
  if (shownKey !== key) {
    setShownKey(key)
    setData(key ? (cache.get(key) as T | undefined) : undefined)
  }

  useEffect(() => {
    if (!key) return
    const controller = new AbortController()
    let disposed = false

    const run = async () => {
      setLoading(true)
      try {
        const result = await fetcherRef.current(controller.signal)
        if (disposed) return
        cache.set(key, result)
        setData(result)
        setError(null)
      } catch (e) {
        if (disposed || controller.signal.aborted) return
        setError(e instanceof Error ? e.message : '加载失败')
      } finally {
        if (!disposed) setLoading(false)
      }
    }

    void run()
    const timer = refreshMs ? window.setInterval(() => void run(), refreshMs) : null
    const onInvalidate = (prefix: string) => {
      if (key.startsWith(prefix)) void run()
    }
    listeners.add(onInvalidate)

    return () => {
      disposed = true
      controller.abort()
      if (timer !== null) window.clearInterval(timer)
      listeners.delete(onInvalidate)
    }
  }, [key, refreshMs, nonce])

  return { data, loading, error, reload }
}
