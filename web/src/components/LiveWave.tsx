import { useEffect, useRef } from 'react'

import type { RatePoint } from '@/lib/api'
import { monotonePath, monotoneTangents, sampleAt } from '@/lib/curve'
import { prefersReducedMotion } from '@/lib/utils'
import { intervalOf, MIN_SCALE, niceCeil, waveGeometry } from '@/lib/wave'

/** 跨档时纵轴过渡多久 */
const SCALE_EASE_MS = 900
/** 限到约 30fps：每帧只挪不到 0.3px，再快肉眼也看不出来，白耗电 */
const FRAME_MS = 32
/** 右边缘留出末端圆点的位置：曲线在这里截断，圆点完整露出来 */
const HEAD_INSET = 7

const easeOut = (t: number) => 1 - Math.pow(1 - t, 3)

/**
 * 英雄卡上的实时波形（自绘 SVG）。
 *
 * **完全由时间驱动**：每一帧按「现在」算每个点的横坐标（见 lib/wave.ts）
 *   x = width − (now − 2×interval − t) × width / WINDOW_MS
 * 位置只和时间有关，跟数据什么时候到达无关，所以绝对连续，不会「先跳一格再弹回」。
 * 新点落在右边缘外两格，到达时只影响画布外的曲线；数据迟到太久时末尾补一个贴边的点，线不会断在半空。
 *
 * now 用的是**手机的时钟**（serverNow = 本机时间 + 两端时钟差）：浏览器跑在另一台设备上，
 * 两边差几秒很常见，直接用 Date.now() 波形会整体错位，甚至最新的点永远滑不进来。
 *
 * 纵轴不随峰值逐帧缩放：峰值 ×1.15 后取整到分档，只有跨档时才用 900ms ease-out 过渡。
 * 每帧直接改 path 的 d，不走 React 渲染。页面不可见、滚出视口时停；「减弱动态效果」下不动，数据到了静态重画。
 */
export function LiveWave({
  rates,
  serverNow,
  height = 64,
  className,
}: {
  rates: RatePoint[]
  /** 估算的手机当前时间 */
  serverNow: () => number
  height?: number
  className?: string
}) {
  // useId 生成的 id 带特殊字符，放进 url(#…) 里不保险，这里自己编一个
  const gradientId = useRef(`hg-wave-${Math.random().toString(36).slice(2, 9)}`).current
  const clipId = `${gradientId}-clip`
  const clipRef = useRef<SVGRectElement>(null)
  const svgRef = useRef<SVGSVGElement>(null)
  const areaRef = useRef<SVGPathElement>(null)
  const lineRef = useRef<SVGPathElement>(null)
  const txRef = useRef<SVGPathElement>(null)
  const headRef = useRef<SVGCircleElement>(null)
  const haloRef = useRef<SVGCircleElement>(null)

  const ratesRef = useRef(rates)
  ratesRef.current = rates
  const nowRef = useRef(serverNow)
  nowRef.current = serverNow

  const widthRef = useRef(0)
  const scale = useRef({ from: MIN_SCALE, to: MIN_SCALE, startedAt: 0, current: MIN_SCALE })

  const draw = (now: number, animateScale: boolean) => {
    const width = widthRef.current - HEAD_INSET
    if (width <= 0) return
    clipRef.current?.setAttribute('width', String(width + 10))
    const data = ratesRef.current

    // 纵轴：先用当前刻度算一遍拿到峰值，跨档了才开始 900ms 的缓动
    const s = scale.current
    const clock = performance.now()
    const probe = waveGeometry(data, now, width, height, s.current)
    const target = niceCeil(probe.peak * 1.15)
    if (target !== s.to) {
      s.from = s.current
      s.to = target
      s.startedAt = clock
    }
    const progress = animateScale ? Math.min(1, (clock - s.startedAt) / SCALE_EASE_MS) : 1
    const next = s.from + (s.to - s.from) * easeOut(progress)
    const { rx, tx } = next === s.current ? probe : waveGeometry(data, now, width, height, next)
    s.current = next

    const tangents = monotoneTangents(rx)
    const line = monotonePath(rx, tangents)
    lineRef.current?.setAttribute('d', line)
    areaRef.current?.setAttribute('d', `${line}L${rx[rx.length - 1][0]},${height}L${rx[0][0]},${height}Z`)
    txRef.current?.setAttribute('d', monotonePath(tx))

    // 末端圆点钉在右边缘的曲线上
    const headY = sampleAt(rx, tangents, width)
    for (const node of [headRef.current, haloRef.current]) {
      node?.setAttribute('cx', String(width))
      node?.setAttribute('cy', String(headY))
    }
  }

  const drawRef = useRef(draw)
  drawRef.current = draw

  /** 减弱动态效果时用的「现在」：不推进，最新的点停在右边缘 */
  const staticNow = () => {
    const data = ratesRef.current
    const last = data[data.length - 1]?.t
    return last ? last + 2 * intervalOf(data) : nowRef.current()
  }
  const staticNowRef = useRef(staticNow)
  staticNowRef.current = staticNow

  useEffect(() => {
    const svg = svgRef.current
    if (!svg) return
    const reduced = prefersReducedMotion()
    let frame: number | null = null
    let lastDraw = 0
    let inView = true

    const loop = (clock: number) => {
      frame = requestAnimationFrame(loop)
      if (clock - lastDraw < FRAME_MS) return
      lastDraw = clock
      drawRef.current(nowRef.current(), true)
    }
    const start = () => {
      if (reduced || frame !== null || document.hidden || !inView) return
      frame = requestAnimationFrame(loop)
    }
    const stop = () => {
      if (frame !== null) cancelAnimationFrame(frame)
      frame = null
    }

    const resize = new ResizeObserver(([entry]) => {
      widthRef.current = entry.contentRect.width
      svg.setAttribute('viewBox', `0 0 ${Math.max(1, widthRef.current)} ${height}`)
      drawRef.current(reduced ? staticNowRef.current() : nowRef.current(), false)
    })
    resize.observe(svg)

    // 滚出视口就别画了
    const intersection = new IntersectionObserver(([entry]) => {
      inView = entry.isIntersecting
      if (inView) start()
      else stop()
    })
    intersection.observe(svg)

    const onVisibility = () => (document.hidden ? stop() : start())
    document.addEventListener('visibilitychange', onVisibility)

    start()
    return () => {
      stop()
      resize.disconnect()
      intersection.disconnect()
      document.removeEventListener('visibilitychange', onVisibility)
    }
  }, [height])

  // 减弱动态效果时只在数据变化时静态重画一次
  useEffect(() => {
    if (prefersReducedMotion()) drawRef.current(staticNowRef.current(), false)
  }, [rates])

  return (
    <svg
      ref={svgRef}
      aria-hidden
      preserveAspectRatio="none"
      className={className}
      style={{
        display: 'block',
        width: '100%',
        height,
        overflow: 'hidden',
        // 左侧渐隐，曲线像是从远处流过来
        maskImage: 'linear-gradient(to right, transparent, #000 12%)',
        WebkitMaskImage: 'linear-gradient(to right, transparent, #000 12%)',
      }}
    >
      <defs>
        <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="var(--color-glow)" stopOpacity="0.34" />
          <stop offset="100%" stopColor="var(--color-glow)" stopOpacity="0" />
        </linearGradient>
      </defs>
      <clipPath id={clipId}>
        <rect ref={clipRef} x="-10" y="-10" width="0" height={height + 20} />
      </clipPath>
      <g clipPath={`url(#${clipId})`}>
        <path ref={areaRef} fill={`url(#${gradientId})`} />
        <path
          ref={txRef}
          fill="none"
          stroke="var(--color-on-brand-2)"
          strokeOpacity="0.45"
          strokeWidth="1.5"
          strokeLinecap="round"
          strokeLinejoin="round"
          vectorEffect="non-scaling-stroke"
        />
        <path
          ref={lineRef}
          fill="none"
          stroke="var(--color-glow)"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          vectorEffect="non-scaling-stroke"
        />
      </g>
      <circle ref={haloRef} r="6" fill="var(--color-glow)" opacity="0.22" />
      <circle ref={headRef} r="3" fill="var(--color-glow)" />
    </svg>
  )
}
