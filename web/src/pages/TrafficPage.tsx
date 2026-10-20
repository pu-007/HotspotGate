import { useMemo, useState } from 'react'
import { ArrowDown, ArrowUp, ChartNoAxesColumn } from 'lucide-react'

import { useGate } from '@/app/gate'
import { LazyTrafficChart } from '@/components/charts'
import { DeviceAvatar } from '@/components/DeviceIcon'
import { PageHeader } from '@/components/PageHeader'
import { Card, CardHeader } from '@/components/ui/card'
import { EmptyState, Skeleton } from '@/components/ui/feedback'
import { SegmentedControl } from '@/components/ui/segmented'
import { useCachedFetch } from '@/hooks/useCachedFetch'
import { useIsDesktop } from '@/hooks/useMediaQuery'
import { fetchHistory, fetchUsage, RANGE_LABELS, type DeviceUsage, type TimeRange } from '@/lib/api'
import { formatBytes, formatPercent, splitUnit } from '@/lib/format'
import { rebucket } from '@/lib/series'
import { cn } from '@/lib/utils'

type Series = 'total' | 'rx' | 'tx'

const RANGE_OPTIONS: Array<{ value: TimeRange; label: string }> = [
  { value: '1h', label: '1 小时' },
  { value: '6h', label: '6 小时' },
  { value: '24h', label: '24 小时' },
  { value: '7d', label: '7 天' },
  { value: '30d', label: '30 天' },
]

const SERIES_OPTIONS: Array<{ value: Series; label: string }> = [
  { value: 'total', label: '合计' },
  { value: 'rx', label: '下行' },
  { value: 'tx', label: '上行' },
]

export function TrafficPage() {
  const [range, setRange] = useState<TimeRange>('24h')

  return (
    <div>
      <PageHeader
        title="流量"
        description="热点转发给连接设备的流量，不含手机自己用掉的部分"
        actions={
          <SegmentedControl
            ariaLabel="时间范围"
            value={range}
            onChange={setRange}
            options={RANGE_OPTIONS}
            stretchOnMobile
          />
        }
      />
      <div className="space-y-4 sm:space-y-5">
        <TrendPanel range={range} />
        <RankingPanel range={range} />
      </div>
    </div>
  )
}

function TrendPanel({ range }: { range: TimeRange }) {
  const { serverNow } = useGate()
  const desktop = useIsDesktop()
  const [series, setSeries] = useState<Series>('total')
  const { data } = useCachedFetch(`history:${range}`, (signal) => fetchHistory(range, undefined, signal), {
    refreshMs: 60_000,
  })
  const points = useMemo(() => (data ? rebucket(data, range, serverNow()) : []), [data, range, serverNow])
  const totals = useMemo(
    () =>
      points.reduce(
        (acc, point) => ({ rx: acc.rx + point.rx, tx: acc.tx + point.tx }),
        { rx: 0, tx: 0 },
      ),
    [points],
  )
  const headline = series === 'rx' ? totals.rx : series === 'tx' ? totals.tx : totals.rx + totals.tx
  const [value, unit] = splitUnit(formatBytes(headline))
  const height = desktop ? 320 : 232

  return (
    <Card rise={1} className="min-w-0">
      <div className="flex flex-col gap-4 px-5 pt-5 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0">
          <p className="text-caption text-text-3">
            {RANGE_LABELS[range]} · {SERIES_OPTIONS.find((option) => option.value === series)?.label}
          </p>
          <div className="mt-1 text-[30px] font-semibold leading-9 tracking-[-0.02em] text-text">
            {data ? (
              <>
                <span className="tabular-nums">{value}</span>
                <span className="ml-1.5 text-h3 font-medium text-text-3">{unit}</span>
              </>
            ) : (
              <Skeleton className="h-9 w-32" />
            )}
          </div>
          <p className="mt-1 flex items-center gap-3 text-caption tabular-nums text-text-3">
            <span className="inline-flex items-center gap-1">
              <ArrowDown className="size-3" />
              下行 {formatBytes(totals.rx)}
            </span>
            <span className="inline-flex items-center gap-1">
              <ArrowUp className="size-3" />
              上行 {formatBytes(totals.tx)}
            </span>
          </p>
        </div>
        <SegmentedControl
          ariaLabel="曲线"
          size="sm"
          value={series}
          onChange={setSeries}
          options={SERIES_OPTIONS}
          className="self-start"
        />
      </div>
      <div className="px-3 pb-4 pt-5 sm:px-4">
        {data ? (
          <LazyTrafficChart key={range} points={points} range={range} series={series} height={height} compact={!desktop} />
        ) : (
          <Skeleton className="w-full rounded-block" style={{ height }} />
        )}
      </div>
    </Card>
  )
}

function RankingPanel({ range }: { range: TimeRange }) {
  const { state, openDevice } = useGate()
  const { data, loading } = useCachedFetch(`usage:${range}`, (signal) => fetchUsage(range, signal), {
    refreshMs: 60_000,
  })
  const devices = useMemo(
    () => [...(data ?? [])].filter((item) => item.total > 0).sort((a, b) => b.total - a.total),
    [data],
  )
  const sum = devices.reduce((acc, item) => acc + item.total, 0)
  const max = devices[0]?.total ?? 1
  const perClient = state?.traffic.perClientAvailable ?? true

  return (
    <Card rise={2}>
      <CardHeader
        title="设备用量排行"
        description={`${RANGE_LABELS[range]} · 按合计流量`}
        actions={loading && data ? <span className="text-caption text-text-4">更新中…</span> : undefined}
      />
      {!data ? (
        <div className="grid gap-x-10 gap-y-5 px-5 pb-6 pt-5 lg:grid-cols-2">
          {Array.from({ length: 4 }).map((_, index) => (
            <div key={index} className="flex items-center gap-3">
              <Skeleton className="size-8 rounded-[10px]" />
              <div className="flex-1 space-y-2">
                <Skeleton className="h-3.5 w-32" />
                <Skeleton className="h-1.5 w-full" />
              </div>
            </div>
          ))}
        </div>
      ) : devices.length === 0 ? (
        <EmptyState
          icon={<ChartNoAxesColumn />}
          title="这段时间还没有分设备数据"
          description={
            perClient
              ? '有设备用网之后，这里会按用量从多到少排出来'
              : '分设备流量暂时不可用，在设置里打开「精确分设备流量」后才能按设备统计'
          }
        />
      ) : (
        <ol
          className="grid gap-x-10 px-2 pb-3 pt-3 lg:grid-flow-col lg:grid-cols-2"
          style={{ gridTemplateRows: `repeat(${Math.ceil(devices.length / 2)}, auto)` }}
        >
          {devices.map((item, index) => (
            <RankingRow
              key={item.mac}
              item={item}
              rank={index + 1}
              ratio={item.total / max}
              share={sum > 0 ? item.total / sum : 0}
              onOpen={() => openDevice(item.mac)}
            />
          ))}
        </ol>
      )}
    </Card>
  )
}

function RankingRow({
  item,
  rank,
  ratio,
  share,
  onOpen,
}: {
  item: DeviceUsage
  rank: number
  ratio: number
  share: number
  onOpen: () => void
}) {
  return (
    <li>
      <button
        type="button"
        onClick={onOpen}
        className="group flex w-full items-center gap-3 rounded-[12px] px-3 py-2.5 text-left transition-colors duration-(--duration-fast) hover:bg-hover"
      >
        <span className="w-4 shrink-0 text-center text-caption font-semibold tabular-nums text-text-4">{rank}</span>
        <DeviceAvatar kind={item.kind} size="sm" />
        <div className="min-w-0 flex-1">
          <div className="flex items-baseline justify-between gap-3">
            <span className="truncate text-[14px] font-medium text-text">{item.name}</span>
            <span className="shrink-0 text-[14px] font-semibold tabular-nums text-text">
              {formatBytes(item.total)}
            </span>
          </div>
          <div className="mt-1.5 flex items-center gap-3">
            <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-sunken">
              <div
                className={cn(
                  'hg-motion-safe-transition h-full rounded-full bg-accent transition-[width] duration-700 ease-emphasized',
                  rank > 1 && 'bg-accent/75',
                )}
                style={{ width: `${Math.max(ratio * 100, 2)}%` }}
              />
            </div>
            <span className="w-9 shrink-0 text-right text-caption tabular-nums text-text-3">
              {formatPercent(share)}
            </span>
          </div>
        </div>
      </button>
    </li>
  )
}
