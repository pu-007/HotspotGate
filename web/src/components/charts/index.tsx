import { lazy, Suspense, useState, type ComponentProps } from 'react'

import { Skeleton } from '@/components/ui/feedback'
import { formatBytes, formatTime } from '@/lib/format'
import type { ChartPoint } from '@/lib/series'
import { cn } from '@/lib/utils'
import type { ChartSeries } from './TrafficAreaChart'

export type { ChartSeries }

/*
 * recharts 体积大（连带 d3 / lodash 一百多 KB），单独切成一个包懒加载：
 * 首屏的英雄卡、读数先出来，图表晚几十毫秒补上，不拖慢第一眼。
 */
const TrafficAreaChart = lazy(() => import('./TrafficAreaChart'))

export function LazyTrafficChart(props: ComponentProps<typeof TrafficAreaChart>) {
  return (
    <Suspense fallback={<Skeleton style={{ height: props.height }} className="w-full rounded-block" />}>
      <TrafficAreaChart {...props} />
    </Suspense>
  )
}

/**
 * 最近 24 小时的逐小时用量小柱图（设备详情里用）。
 * 24 根柱子用不着 recharts，自己画更轻，悬停显示「14:00 · 120 MB」。
 */
export function UsageBars({ points, height = 72 }: { points: ChartPoint[]; height?: number }) {
  const [hover, setHover] = useState<number | null>(null)
  const max = Math.max(1, ...points.map((point) => point.total))
  const total = points.reduce((sum, point) => sum + point.total, 0)
  const active = hover !== null ? points[hover] : null

  if (points.length === 0) return <Skeleton style={{ height: height + 22 }} className="w-full" />

  return (
    <div role="img" aria-label={`最近 24 小时共 ${formatBytes(total)}`}>
      <div className="relative" style={{ height }} onMouseLeave={() => setHover(null)}>
        {active && hover !== null && (
          <div
            className="pointer-events-none absolute -top-9 z-10 whitespace-nowrap rounded-[8px] bg-text px-2 py-1 text-[11px] font-medium text-surface shadow-overlay"
            style={{
              left: `${((hover + 0.5) / points.length) * 100}%`,
              translate: hover < 3 ? '-15% 0' : hover > points.length - 4 ? '-85% 0' : '-50% 0',
            }}
          >
            {formatTime(active.t)} · {formatBytes(active.total)}
          </div>
        )}
        <div className="flex h-full items-end gap-[3px]">
          {points.map((point, index) => {
            const ratio = point.total / max
            return (
              <div
                key={point.t}
                className="flex h-full flex-1 items-end"
                onMouseEnter={() => setHover(index)}
              >
                <div
                  className={cn(
                    'w-full rounded-[3px] transition-[background-color,height] duration-(--duration-base)',
                    point.total > 0
                      ? hover === index
                        ? 'bg-accent'
                        : 'bg-accent/70'
                      : 'bg-border',
                  )}
                  style={{ height: point.total > 0 ? `${Math.max(ratio * 100, 4)}%` : 2 }}
                />
              </div>
            )
          })}
        </div>
      </div>
      <div className="mt-2 flex justify-between text-micro text-text-4">
        <span>{formatTime(points[0].t)}</span>
        <span>{formatTime(points[Math.floor(points.length / 2)].t)}</span>
        <span>现在</span>
      </div>
    </div>
  )
}
