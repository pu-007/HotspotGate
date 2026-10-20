import { useId, useMemo, useState } from 'react'
import { Area, AreaChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

import type { TimeRange } from '@/lib/api'
import { formatBytes } from '@/lib/format'
import {
  byteTicks,
  formatAxisBytes,
  formatBucketLabel,
  formatTick,
  timeTicks,
  type ChartPoint,
} from '@/lib/series'

export type ChartSeries = 'rx' | 'tx' | 'total' | 'both'

const SERIES_LABEL: Record<'rx' | 'tx' | 'total', string> = {
  rx: '下行',
  tx: '上行',
  total: '合计',
}

/**
 * 流量面积图（recharts，按需单独打包，见 charts/index.tsx 的懒加载）。
 *
 * 规范：平滑曲线（monotone），线宽 2，下方 accent 渐变（顶 22% → 底 0）；
 * 上下行双序列时上行用 text4 虚线。坐标轴刻度精简、网格线极淡。
 * 只在首次出现时播一次描线动画，后台定时刷新不再重播，免得图每分钟抖一下。
 */
export default function TrafficAreaChart({
  points,
  range,
  series,
  height,
  compact = false,
}: {
  points: ChartPoint[]
  range: TimeRange
  series: ChartSeries
  height: number
  compact?: boolean
}) {
  const gradientId = `hg-area-${useId().replace(/[^a-zA-Z0-9_-]/g, '')}`
  const [animated, setAnimated] = useState(false)
  const mainKey = series === 'both' ? 'rx' : series

  const { domain, ticks } = useMemo(() => {
    const max = points.reduce(
      (acc, point) => Math.max(acc, series === 'both' ? Math.max(point.rx, point.tx) : point[mainKey]),
      0,
    )
    return byteTicks(max, compact ? 2 : 3)
  }, [points, series, mainKey, compact])

  const xTicks = useMemo(() => timeTicks(points, range, compact), [points, range, compact])
  if (points.length === 0) return null
  const first = points[0].t
  const last = points[points.length - 1].t

  const axisTick = { fontSize: 11, fill: 'var(--color-text-3)' }

  return (
    <ResponsiveContainer width="100%" height={height}>
      <AreaChart data={points} margin={{ top: 8, right: 8, bottom: 0, left: 0 }}>
        <defs>
          <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="var(--color-accent)" stopOpacity={0.22} />
            <stop offset="100%" stopColor="var(--color-accent)" stopOpacity={0} />
          </linearGradient>
        </defs>
        <CartesianGrid vertical={false} stroke="var(--color-border)" strokeOpacity={0.8} />
        <XAxis
          dataKey="t"
          type="number"
          scale="time"
          domain={[first, last]}
          ticks={xTicks}
          tickFormatter={(value: number) => formatTick(value, range)}
          axisLine={false}
          tickLine={false}
          tick={axisTick}
          tickMargin={10}
          interval={0}
        />
        <YAxis
          domain={domain}
          ticks={ticks}
          tickFormatter={formatAxisBytes}
          axisLine={false}
          tickLine={false}
          tick={axisTick}
          width={48}
          tickMargin={8}
          interval={0}
        />
        <Tooltip
          content={<ChartTooltip series={series} />}
          cursor={{ stroke: 'var(--color-border-strong)', strokeWidth: 1, strokeDasharray: '4 4' }}
          isAnimationActive={false}
          wrapperStyle={{ outline: 'none', zIndex: 10 }}
          offset={14}
        />
        <Area
          type="monotone"
          dataKey={mainKey}
          name={SERIES_LABEL[mainKey]}
          stroke="var(--color-accent)"
          strokeWidth={2}
          fill={`url(#${gradientId})`}
          activeDot={{ r: 4, fill: 'var(--color-surface)', stroke: 'var(--color-accent)', strokeWidth: 2 }}
          dot={false}
          isAnimationActive={!animated}
          animationDuration={700}
          animationEasing="ease-out"
          onAnimationEnd={() => setAnimated(true)}
        />
        {series === 'both' && (
          <Area
            type="monotone"
            dataKey="tx"
            name="上行"
            stroke="var(--color-text-4)"
            strokeWidth={1.5}
            strokeDasharray="4 4"
            fill="transparent"
            activeDot={{ r: 3, fill: 'var(--color-surface)', stroke: 'var(--color-text-3)', strokeWidth: 1.5 }}
            dot={false}
            isAnimationActive={!animated}
            animationDuration={700}
            animationEasing="ease-out"
          />
        )}
      </AreaChart>
    </ResponsiveContainer>
  )
}

function ChartTooltip({
  active,
  payload,
  series,
}: {
  active?: boolean
  payload?: Array<{ payload: ChartPoint }>
  series: ChartSeries
}) {
  if (!active || !payload?.length) return null
  const point = payload[0].payload
  const rows: Array<{ label: string; value: number; tone: 'accent' | 'muted' }> =
    series === 'both'
      ? [
          { label: '下行', value: point.rx, tone: 'accent' },
          { label: '上行', value: point.tx, tone: 'muted' },
        ]
      : [{ label: SERIES_LABEL[series], value: point[series], tone: 'accent' }]

  return (
    <div className="min-w-[156px] rounded-[12px] border bg-surface px-3 py-2.5 shadow-overlay">
      <p className="text-caption text-text-3">{formatBucketLabel(point)}</p>
      <div className="mt-1.5 space-y-1">
        {rows.map((row) => (
          <div key={row.label} className="flex items-center gap-2 text-[13px]">
            <span
              className={
                row.tone === 'accent'
                  ? 'h-0.5 w-3 rounded-full bg-accent'
                  : 'h-0 w-3 border-t-[1.5px] border-dashed border-text-4'
              }
            />
            <span className="text-text-2">{row.label}</span>
            <span className="ml-auto pl-4 font-semibold tabular-nums text-text">
              {formatBytes(row.value)}
            </span>
          </div>
        ))}
      </div>
    </div>
  )
}
