import { useLayoutEffect, useRef } from 'react'

import { cn } from '@/lib/utils'

interface Props {
  value: number
  /** 把插值出来的中间值渲染成文本，例如 formatBytes。 */
  format: (value: number) => string
  className?: string
  durationMs?: number
}

/** 越接近终点越慢，数字落定时不会显得戛然而止。 */
function easeOutCubic(t: number): number {
  return 1 - Math.pow(1 - t, 3)
}

const prefersReducedMotion = () =>
  typeof window !== 'undefined' &&
  window.matchMedia?.('(prefers-reduced-motion: reduce)').matches

/**
 * 会滚动过渡的数值。
 *
 * 直接把新值写上去，屏幕上就是「啪」地跳一下；这里在旧值和新值之间做插值，
 * 每帧重新格式化，于是 `545 MB → 898 MB` 是滚上去的。
 *
 * 每帧**直接改 DOM 的 textContent**，不走 setState：一个 650ms 的动画有约 40 帧，
 * 页面上又有好几个这样的数字，若每帧都触发 React 重渲染，主线程会被占满，
 * 同时进行的弹窗/折叠动画就会掉帧。
 *
 * 正因为文本由 effect 接管，JSX 里不能再放内容——否则 React 一重渲染就会把
 * 动画中间值冲掉。
 */
export function AnimatedNumber({ value, format, className, durationMs = 650 }: Props) {
  const ref = useRef<HTMLSpanElement>(null)
  const fromRef = useRef(value)
  const frameRef = useRef<number | null>(null)

  // format 常常是内联箭头函数，放进依赖会让 effect 每次渲染都重跑
  const formatRef = useRef(format)
  formatRef.current = format

  useLayoutEffect(() => {
    const node = ref.current
    if (!node) return

    const from = fromRef.current
    const render = (v: number) => {
      node.textContent = formatRef.current(v)
    }

    if (from === value || prefersReducedMotion()) {
      fromRef.current = value
      render(value)
      return
    }

    const start = performance.now()
    const delta = value - from

    const tick = (now: number) => {
      const progress = Math.min(1, (now - start) / durationMs)
      render(from + delta * easeOutCubic(progress))

      if (progress < 1) {
        frameRef.current = requestAnimationFrame(tick)
      } else {
        fromRef.current = value
        frameRef.current = null
      }
    }
    frameRef.current = requestAnimationFrame(tick)

    return () => {
      if (frameRef.current === null) return
      cancelAnimationFrame(frameRef.current)
      frameRef.current = null
      // 中途被打断时把起点定在当前进度，下一段动画才不会跳回去
      const progress = Math.min(1, (performance.now() - start) / durationMs)
      fromRef.current = from + delta * easeOutCubic(progress)
    }
  }, [value, durationMs])

  return <span ref={ref} className={cn('tabular', className)} />
}
