import { useMemo, useState, type KeyboardEvent } from 'react'
import { ArrowDown, ArrowUp, ChevronRight, Gauge, QrCode, Search, SearchX } from 'lucide-react'

import { useGate, useMinuteNow } from '@/app/gate'
import { DeviceAvatar } from '@/components/DeviceIcon'
import { DeviceRow } from '@/components/DeviceRow'
import { PageHeader } from '@/components/PageHeader'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Badge, Banner, EmptyState, Skeleton } from '@/components/ui/feedback'
import { Input } from '@/components/ui/input'
import { SegmentedControl } from '@/components/ui/segmented'
import { useToast } from '@/components/ui/toast'
import { useCachedFetch } from '@/hooks/useCachedFetch'
import { routeHref } from '@/hooks/useHashRoute'
import { useIsDesktop } from '@/hooks/useMediaQuery'
import { useStickyOrder } from '@/hooks/useStickyOrder'
import { fetchDevices, updateSettings } from '@/lib/api'
import {
  isIdle,
  matchesQuery,
  mergeDevices,
  onlineViews,
  totalRate,
  type DeviceView,
} from '@/lib/devices'
import { formatBytes, formatDuration, formatRate, formatRelative } from '@/lib/format'
import { cn } from '@/lib/utils'

type Filter = 'online' | 'all'
type SortKey = 'rate' | 'session' | 'lifetime' | 'duration'

export function DevicesPage() {
  const { state, serverNow, openDevice } = useGate()
  const now = useMinuteNow(serverNow)
  const desktop = useIsDesktop()
  const [filter, setFilter] = useState<Filter>('online')
  const [query, setQuery] = useState('')
  const [sort, setSort] = useState<{ key: SortKey; dir: 'desc' | 'asc' } | null>(null)
  const { data: records } = useCachedFetch('devices', fetchDevices, { refreshMs: 30_000 })

  const clients = state?.clients ?? []
  const views = useMemo(() => onlineViews(clients, records), [clients, records])
  const online = useStickyOrder(views, (device) => device.key, totalRate)
  const all = useMemo(() => mergeDevices(online, records), [online, records])

  const visible = useMemo(() => {
    const base = (filter === 'online' ? online : all).filter((device) => matchesQuery(device, query))
    if (!sort) return base
    const value = (device: DeviceView): number => {
      switch (sort.key) {
        case 'rate':
          return device.online ? totalRate(device) : -1
        case 'session':
          return device.sessionBytes ?? -1
        case 'lifetime':
          return device.lifetimeBytes
        case 'duration':
          return device.online ? device.connectedMillis : -(now - device.lastSeenAt)
      }
    }
    const factor = sort.dir === 'desc' ? -1 : 1
    return [...base].sort((a, b) => (value(a) - value(b)) * factor)
  }, [filter, online, all, query, sort, now])

  if (!state) return <DevicesSkeleton />

  const total = records ? all.length : null

  return (
    <div>
      <PageHeader
        title="设备"
        description={
          total !== null
            ? `${online.length} 台在线 · 历史上连过 ${total} 台`
            : `${online.length} 台在线`
        }
      />

      <div className="hg-rise mb-4 flex flex-col gap-3 sm:flex-row sm:items-center" style={{ animationDelay: '40ms' }}>
        <Input
          type="search"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="搜索名称、IP、MAC 或标签"
          aria-label="搜索设备"
          leading={<Search />}
          wrapperClassName="sm:max-w-[340px]"
          className="bg-surface shadow-card [border-color:var(--color-border)] hover:border-border-strong"
        />
        <SegmentedControl
          ariaLabel="筛选设备"
          value={filter}
          onChange={setFilter}
          stretchOnMobile
          className="sm:ml-auto"
          options={[
            { value: 'online', label: <>在线 <Count value={online.length} /></> },
            { value: 'all', label: <>全部 {total !== null && <Count value={total} />}</> },
          ]}
        />
      </div>

      {!state.traffic.perClientAvailable && (
        <PreciseTrafficBanner enabled={state.settings.preciseClientTraffic} />
      )}

      {visible.length === 0 ? (
        <Card className="hg-rise" style={{ animationDelay: '80ms' }}>
          {query ? (
            <EmptyState
              icon={<SearchX />}
              title={`没找到「${query.trim()}」`}
              description="换个关键词试试，名字、IP、MAC、标签都能搜"
              action={
                <Button variant="secondary" size="sm" onClick={() => setQuery('')}>
                  清空搜索
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon={<QrCode />}
              title="还没有设备连接"
              description="让对方扫码就能加入，二维码在概览页"
              action={
                <a
                  href={routeHref('/')}
                  className="inline-flex h-[30px] items-center rounded-[8px] px-3 text-[13px] font-medium text-accent hover:bg-accent-soft"
                >
                  去概览页
                </a>
              }
            />
          )}
        </Card>
      ) : desktop ? (
        <DeviceTable devices={visible} now={now} sort={sort} onSort={setSort} onOpen={openDevice} />
      ) : (
        <Card className="hg-rise overflow-hidden py-1" style={{ animationDelay: '80ms' }}>
          {visible.map((device) => (
            <DeviceRow key={device.key} device={device} now={now} onClick={() => openDevice(device.key)} />
          ))}
        </Card>
      )}
    </div>
  )
}

function Count({ value }: { value: number }) {
  return <span className="tabular-nums text-text-4">{value}</span>
}

/** 分设备流量不可用：硬件加速绕过了统计。没开精确统计就给一个直接打开的按钮。 */
function PreciseTrafficBanner({ enabled }: { enabled: boolean }) {
  const { refresh } = useGate()
  const toast = useToast()
  const [busy, setBusy] = useState(false)

  const turnOn = async () => {
    setBusy(true)
    try {
      await updateSettings({ preciseClientTraffic: true })
      toast('已打开精确分设备流量', { tone: 'success' })
      await refresh(true)
    } catch (e) {
      toast(e instanceof Error ? e.message : '没能打开', { tone: 'error' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Banner
      tone="warning"
      className="hg-rise mb-4"
      icon={<Gauge />}
      title="分设备流量暂时不准"
      description={
        enabled
          ? '已经打开了精确统计，等几秒让计数器接上；一直不好的话，检查 App 是否拿到了 root。'
          : '系统的转发硬件加速绕过了统计。打开「精确分设备流量」就能按设备算，代价是高速时略费电。'
      }
      action={
        !enabled && (
          <Button variant="secondary" size="sm" loading={busy} onClick={turnOn}>
            打开精确统计
          </Button>
        )
      }
    />
  )
}

function DeviceTable({
  devices,
  now,
  sort,
  onSort,
  onOpen,
}: {
  devices: DeviceView[]
  now: number
  sort: { key: SortKey; dir: 'desc' | 'asc' } | null
  onSort: (sort: { key: SortKey; dir: 'desc' | 'asc' } | null) => void
  onOpen: (key: string) => void
}) {
  // 点表头：降序 → 升序 → 恢复默认排序
  const toggle = (key: SortKey) => {
    if (!sort || sort.key !== key) onSort({ key, dir: 'desc' })
    else if (sort.dir === 'desc') onSort({ key, dir: 'asc' })
    else onSort(null)
  }

  const head = (key: SortKey | null, label: string, align: 'left' | 'right' = 'left') => {
    const active = key && sort?.key === key
    return (
      <th
        scope="col"
        aria-sort={active ? (sort?.dir === 'desc' ? 'descending' : 'ascending') : undefined}
        className={cn('h-11 px-4 font-medium', align === 'right' && 'text-right')}
      >
        {key ? (
          <button
            type="button"
            onClick={() => toggle(key)}
            className={cn(
              '-mx-1.5 inline-flex items-center gap-1 rounded-[6px] px-1.5 py-0.5 transition-colors hover:bg-hover hover:text-text-2',
              active && 'text-text-2',
            )}
          >
            {label}
            {active ? (
              sort?.dir === 'desc' ? <ArrowDown className="size-3" /> : <ArrowUp className="size-3" />
            ) : null}
          </button>
        ) : (
          label
        )}
      </th>
    )
  }

  const onRowKey = (event: KeyboardEvent<HTMLTableRowElement>, key: string) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      onOpen(key)
    }
  }

  return (
    <Card className="hg-rise overflow-hidden" style={{ animationDelay: '80ms' }}>
      <table className="w-full table-fixed border-collapse text-left">
        <colgroup>
          <col />
          <col className="w-[150px]" />
          <col className="w-[128px]" />
          <col className="w-[112px]" />
          <col className="w-[112px]" />
          <col className="w-[132px]" />
          <col className="w-11" />
        </colgroup>
        <thead className="border-b text-caption text-text-3">
          <tr>
            {head(null, '设备')}
            {head(null, 'IP 地址')}
            {head('rate', '实时速率', 'right')}
            {head('session', '本次流量', 'right')}
            {head('lifetime', '累计流量', 'right')}
            {head('duration', '在线时长')}
            <th aria-label="打开详情" />
          </tr>
        </thead>
        <tbody>
          {devices.map((device) => {
            const idle = isIdle(device)
            return (
              <tr
                key={device.key}
                tabIndex={0}
                onClick={() => onOpen(device.key)}
                onKeyDown={(event) => onRowKey(event, device.key)}
                aria-label={`${device.name}，打开详情`}
                className="group cursor-pointer border-b transition-colors duration-(--duration-fast) last:border-0 hover:bg-hover focus-visible:-outline-offset-2"
              >
                <td className="px-4 py-3">
                  <div className="flex min-w-0 items-center gap-3">
                    <DeviceAvatar kind={device.kind} offline={!device.online} />
                    <div className="min-w-0">
                      <div className="flex min-w-0 items-center gap-2">
                        <span
                          className={cn(
                            'truncate text-[14px] font-semibold',
                            device.online ? 'text-text' : 'text-text-2',
                          )}
                        >
                          {device.name}
                        </span>
                        {device.tags.slice(0, 2).map((tag) => (
                          <Badge key={tag} tone="accent" className="h-5 px-1.5 text-[11px]">
                            {tag}
                          </Badge>
                        ))}
                      </div>
                      <p className="mt-0.5 truncate text-caption text-text-3">
                        {[device.kindLabel, device.group].filter(Boolean).join(' · ')}
                      </p>
                    </div>
                  </div>
                </td>
                <td className={cn('px-4 font-mono text-[13px]', device.online ? 'text-text-2' : 'text-text-3')}>
                  {device.ip ?? '—'}
                </td>
                <td className="px-4 text-right text-[13px]">
                  {!device.online || !device.trafficAvailable ? (
                    <span className="text-text-4">—</span>
                  ) : idle ? (
                    <span className="text-text-3">空闲</span>
                  ) : (
                    <span className="font-semibold tabular-nums text-accent">{formatRate(totalRate(device))}</span>
                  )}
                </td>
                <td className="px-4 text-right text-[13px] tabular-nums text-text-2">
                  {device.sessionBytes !== null ? formatBytes(device.sessionBytes) : <span className="text-text-4">—</span>}
                </td>
                <td className="px-4 text-right text-[13px] tabular-nums text-text-2">
                  {formatBytes(device.lifetimeBytes)}
                </td>
                <td className="px-4 text-[13px]">
                  {device.online ? (
                    <span className="text-text-2">{formatDuration(device.connectedMillis)}</span>
                  ) : (
                    <span className="text-text-3">{formatRelative(device.lastSeenAt, now)}在线</span>
                  )}
                </td>
                <td className="pr-3">
                  <ChevronRight className="size-4 text-text-4 transition-transform duration-(--duration-base) group-hover:translate-x-0.5" />
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </Card>
  )
}

function DevicesSkeleton() {
  return (
    <div aria-busy="true" aria-label="正在加载">
      <Skeleton className="h-8 w-24" />
      <Skeleton className="mt-2 h-4 w-40" />
      <div className="mt-6 flex gap-3">
        <Skeleton className="h-10 w-full max-w-[340px]" />
        <Skeleton className="ml-auto h-9 w-40" />
      </div>
      <div className="mt-4 space-y-px overflow-hidden rounded-card border bg-surface">
        {Array.from({ length: 4 }).map((_, index) => (
          <div key={index} className="flex items-center gap-3 px-4 py-3.5">
            <Skeleton className="size-9 rounded-block" />
            <div className="flex-1 space-y-2">
              <Skeleton className="h-3.5 w-36" />
              <Skeleton className="h-3 w-24" />
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}

