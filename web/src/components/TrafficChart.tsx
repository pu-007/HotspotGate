import { useMemo } from 'react'
import {
  Area,
  AreaChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import { formatBytes, formatBytesCompact } from '@/lib/format'
import type { TrafficPoint } from '@/lib/api'

interface Props {
  points: TrafficPoint[]
  bucketMs: number
  height?: number
}

/**
 * 流量趋势图。
 *
 * 配色沿用 stone 体系：下行是近黑的主色，上行降一档灰度，靠深浅区分而不是靠彩色，
 * 和面板其余部分保持同一种克制观感。
 */
export function TrafficChart({ points, bucketMs, height = 220 }: Props) {
  const data = useMemo(
    () =>
      points.map((point) => ({
        t: point.t,
        label: formatTimeLabel(point.t, bucketMs),
        rx: point.rx,
        tx: point.tx,
      })),
    [points, bucketMs],
  )

  if (data.length === 0) {
    return (
      <div
        className="flex items-center justify-center rounded-xl border border-dashed text-xs text-muted-foreground"
        style={{ height }}
      >
        这段时间还没有流量记录
      </div>
    )
  }

  return (
    <div style={{ height }} className="w-full">
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
          <defs>
            <linearGradient id="fillRx" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="var(--color-foreground)" stopOpacity={0.18} />
              <stop offset="100%" stopColor="var(--color-foreground)" stopOpacity={0.02} />
            </linearGradient>
            <linearGradient id="fillTx" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="var(--color-muted-foreground)" stopOpacity={0.16} />
              <stop offset="100%" stopColor="var(--color-muted-foreground)" stopOpacity={0.02} />
            </linearGradient>
          </defs>

          <CartesianGrid
            strokeDasharray="3 3"
            stroke="var(--color-border)"
            vertical={false}
          />
          <XAxis
            dataKey="label"
            tick={{ fontSize: 11, fill: 'var(--color-muted-foreground)' }}
            tickLine={false}
            axisLine={false}
            minTickGap={28}
          />
          <YAxis
            tick={{ fontSize: 11, fill: 'var(--color-muted-foreground)' }}
            tickLine={false}
            axisLine={false}
            width={44}
            tickFormatter={formatBytesCompact}
          />
          <Tooltip content={<ChartTooltip />} cursor={{ stroke: 'var(--color-border)' }} />

          <Area
            type="monotone"
            dataKey="rx"
            name="下行"
            stroke="var(--color-foreground)"
            strokeWidth={1.6}
            fill="url(#fillRx)"
            isAnimationActive
            animationDuration={520}
            animationEasing="ease-out"
          />
          <Area
            type="monotone"
            dataKey="tx"
            name="上行"
            stroke="var(--color-muted-foreground)"
            strokeWidth={1.4}
            strokeDasharray="4 3"
            fill="url(#fillTx)"
            isAnimationActive
            animationDuration={520}
            animationEasing="ease-out"
            animationBegin={60}
          />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  )
}

interface TooltipPayloadItem {
  name?: string
  value?: number
  dataKey?: string
}

function ChartTooltip({
  active,
  payload,
  label,
}: {
  active?: boolean
  payload?: TooltipPayloadItem[]
  label?: string
}) {
  if (!active || !payload?.length) return null

  return (
    <div className="rounded-xl border bg-popover px-3 py-2 shadow-sm">
      <p className="mb-1 text-xs text-muted-foreground">{label}</p>
      {payload.map((item) => (
        <div key={item.dataKey} className="flex items-center gap-3 text-xs">
          <span
            className="size-1.5 rounded-full"
            style={{
              backgroundColor:
                item.dataKey === 'rx'
                  ? 'var(--color-foreground)'
                  : 'var(--color-muted-foreground)',
            }}
          />
          <span className="text-muted-foreground">{item.name}</span>
          <span className="ml-auto font-medium tabular">{formatBytes(item.value ?? 0)}</span>
        </div>
      ))}
    </div>
  )
}

/** 桶跨度决定横轴标签的粒度：分钟级显示时:分，小时级以上显示日期。 */
function formatTimeLabel(timestamp: number, bucketMs: number): string {
  const date = new Date(timestamp)
  const pad = (value: number) => String(value).padStart(2, '0')

  if (bucketMs >= 60 * 60_000) {
    return `${date.getMonth() + 1}/${pad(date.getDate())} ${pad(date.getHours())}:00`
  }
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`
}
