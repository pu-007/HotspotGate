import { useMemo } from 'react'
import { ArrowDownUp, Battery, BatteryCharging, CardSim, Clock, MonitorSmartphone, Network, QrCode, RefreshCw, WifiOff } from 'lucide-react'

import { useGate, useTickingUptime } from '@/app/gate'
import { LazyTrafficChart } from '@/components/charts'
import { DeviceRow } from '@/components/DeviceRow'
import { HeroCard } from '@/components/HeroCard'
import { LinearProgress, usageTone } from '@/components/Meters'
import { RollingNumber } from '@/components/RollingNumber'
import { Metric, StatTile } from '@/components/StatTile'
import { Button } from '@/components/ui/button'
import { Card, CardHeader } from '@/components/ui/card'
import { Banner, EmptyState, Skeleton } from '@/components/ui/feedback'
import { useCachedFetch } from '@/hooks/useCachedFetch'
import { routeHref } from '@/hooks/useHashRoute'
import { useIsDesktop } from '@/hooks/useMediaQuery'
import { useStickyOrder } from '@/hooks/useStickyOrder'
import { fetchDhcpServiceStatus, fetchHistory, type GateState } from '@/lib/api'
import { fromClient, isIdle, totalRate } from '@/lib/devices'
import { formatBytes, formatClock, formatDateTime, formatLimit, formatToday, greeting } from '@/lib/format'
import { rebucket } from '@/lib/series'

export function OverviewPage() {
  const { state, error, refresh } = useGate()

  if (!state) {
    return error ? (
      <Card className="hg-rise mt-6">
        <EmptyState
          icon={<WifiOff />}
          title="连不上 HotspotGate"
          description={`${error}。确认这台设备还连着热点，手机上的 HotspotGate 在运行。`}
          action={
            <Button variant="primary" icon={<RefreshCw />} onClick={() => void refresh(true)}>
              重新连接
            </Button>
          }
        />
      </Card>
    ) : (
      <OverviewSkeleton />
    )
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <header className="hg-rise hidden items-end justify-between lg:flex">
        <div>
          <h1 className="text-h1 text-text">{greeting()}</h1>
          <p className="mt-1 text-callout text-text-3">{formatToday()}</p>
        </div>
      </header>

      {state.hotspot.error && (
        <Banner tone="warning" title="热点报告了一个问题" description={state.hotspot.error} className="hg-rise" />
      )}

      <HeroCard state={state} className="hg-rise" />
      <StatTiles state={state} />

      <div className="grid gap-4 sm:gap-5 lg:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
        <TrendCard />
        <OnlineCard state={state} />
      </div>
    </div>
  )
}

function StatTiles({ state }: { state: GateState }) {
  const { traffic, clients } = state
  const { data: dhcp } = useCachedFetch('dhcp:status', fetchDhcpServiceStatus, { refreshMs: 5_000 })
  const today = traffic.todayRx + traffic.todayTx
  const devices = clients.map((client) => fromClient(client))
  const idle = devices.filter(isIdle).length
  const dataSim = state.sims.find((sim) => sim.isDefaultData) ?? state.sims[0]

  return (
    <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-6">
      <StatTile
        rise={1}
        label="今日流量"
        icon={<ArrowDownUp />}
        href={routeHref('/traffic')}
        value={
          <RollingNumber
            value={today}
            format={formatBytes}
            unitClassName="ml-1 text-[15px] font-medium text-text-3"
          />
        }
        caption={`↓ ${formatBytes(traffic.todayRx)} · ↑ ${formatBytes(traffic.todayTx)}`}
      />
      <StatTile
        rise={2}
        label="在线设备"
        icon={<MonitorSmartphone />}
        href={routeHref('/devices')}
        value={<Metric value={clients.length} unit="台" />}
        caption={
          clients.length === 0
            ? '还没有设备连上'
            : idle === 0
              ? '都在用网'
              : idle === clients.length
                ? '都在空闲'
                : `其中 ${idle} 台空闲`
        }
      />
      <UptimeTile uptimeMs={state.hotspot.uptimeMs} />
      <StatTile
        rise={5}
        label="手机电量"
        icon={state.hotspot.batteryCharging ? <BatteryCharging /> : <Battery />}
        value={<Metric value={state.hotspot.batteryPercent} unit="%" />}
        caption={
          state.hotspot.batteryCharging
            ? '正在充电'
            : state.hotspot.batteryPlugged
              ? '已接电 · 未充电'
              : '未接电'
        }
      />
      <StatTile
        rise={4}
        label="数据卡本月用量"
        icon={<CardSim />}
        href={routeHref('/sim')}
        value={
          dataSim ? (
            <RollingNumber
              value={dataSim.consumedBytes}
              format={formatBytes}
              unitClassName="ml-1 text-[15px] font-medium text-text-3"
            />
          ) : (
            <span className="text-text-4">—</span>
          )
        }
        caption={
          !dataSim
            ? '没读到 SIM 卡'
            : dataSim.quotaEnabled
              ? dataSim.breached
                ? `已超出上限 ${formatLimit(dataSim.limitBytes)}`
                : (
                    <>
                      <span className="max-sm:hidden">共 {formatLimit(dataSim.limitBytes)} · </span>剩{' '}
                      {formatBytes(dataSim.remainingBytes)}
                    </>
                  )
              : `${dataSim.carrierName} · 未设上限`
        }
        footer={
          dataSim?.quotaEnabled ? (
            <LinearProgress ratio={dataSim.usedRatio} tone={usageTone(dataSim.usedRatio, dataSim.breached)} />
          ) : undefined
        }
      />
      <StatTile
        rise={6}
        label="DHCP 服务"
        icon={<Network />}
        value={
          <span className={dhcp?.hookLoaded ? 'text-accent' : undefined}>
            {!dhcp?.checked ? '检测中' : dhcp.hookLoaded ? '已加载' : '未加载'}
          </span>
        }
        caption={
          !dhcp?.checked
            ? '正在检查 Vector Hook'
            : !dhcp.available
              ? '地址保留模块没有响应'
              : dhcp.hookLoaded
                ? '固定地址服务已运行'
                : 'Vector Hook 尚未运行'
        }
      />
    </div>
  )
}

/** 运行时长：秒针本地每秒走，下一帧状态到了再校准。 */
function UptimeTile({ uptimeMs }: { uptimeMs: number }) {
  const { serverNow } = useGate()
  const uptime = useTickingUptime(uptimeMs)
  const { days, clock } = formatClock(uptime)
  return (
    <StatTile
      rise={3}
      label="运行时长"
      icon={<Clock />}
      value={
        uptime > 0 ? (
          days > 0 ? (
            <Metric value={days} unit={<>天 <span className="text-text-2">{clock.slice(0, 5)}</span></>} />
          ) : (
            <span className="tabular-nums">{clock}</span>
          )
        ) : (
          <span className="text-text-4">—</span>
        )
      }
      caption={uptime > 0 ? `自 ${formatDateTime(serverNow() - uptime, serverNow())} 起` : '服务还没起来'}
    />
  )
}

function TrendCard() {
  const { serverNow } = useGate()
  const desktop = useIsDesktop()
  const { data } = useCachedFetch('history:24h', (signal) => fetchHistory('24h', undefined, signal), {
    refreshMs: 60_000,
  })
  const points = useMemo(() => (data ? rebucket(data, '24h', serverNow()) : []), [data, serverNow])
  const total = points.reduce((sum, point) => sum + point.total, 0)

  return (
    <Card rise={5} className="min-w-0">
      <CardHeader
        title="流量趋势"
        description={data ? `最近 24 小时 · 共 ${formatBytes(total)}` : '最近 24 小时'}
        actions={
          <div className="flex items-center gap-3 text-caption text-text-3">
            <span className="flex items-center gap-1.5">
              <span className="h-0.5 w-3 rounded-full bg-accent" />
              下行
            </span>
            <span className="flex items-center gap-1.5">
              <span className="w-3 border-t-[1.5px] border-dashed border-text-4" />
              上行
            </span>
          </div>
        }
      />
      <div className="px-3 pb-4 pt-4 sm:px-4">
        {data ? (
          <LazyTrafficChart points={points} range="24h" series="both" height={desktop ? 236 : 188} compact={!desktop} />
        ) : (
          <Skeleton className="w-full rounded-block" style={{ height: desktop ? 236 : 188 }} />
        )}
      </div>
    </Card>
  )
}

function OnlineCard({ state }: { state: GateState }) {
  const { serverNow, openDevice } = useGate()
  const devices = useStickyOrder(
    state.clients.map((client) => fromClient(client)),
    (device) => device.key,
    totalRate,
  )
  const top = devices.slice(0, 5)

  return (
    <Card rise={6} className="flex min-w-0 flex-col">
      <CardHeader
        title="在线设备"
        description={devices.length > 0 ? `${devices.length} 台在线` : '还没有设备'}
        actions={
          devices.length > 0 && (
            <a
              href={routeHref('/devices')}
              className="-mr-1.5 rounded-[8px] px-1.5 py-0.5 text-callout font-medium text-accent transition-colors hover:bg-accent-soft"
            >
              全部
            </a>
          )
        }
      />
      {top.length === 0 ? (
        <EmptyState
          icon={<QrCode />}
          title={state.hotspot.enabled ? '还没有设备连接' : '热点已关闭'}
          description={state.hotspot.enabled ? '让对方扫码就能加入' : '开启热点后，连上的设备会出现在这里'}
          className="flex-1 py-10"
        />
      ) : (
        <div className="mt-2 pb-2">
          {top.map((device) => (
            <DeviceRow key={device.key} device={device} now={serverNow()} onClick={() => openDevice(device.key)} />
          ))}
          {devices.length > top.length && (
            <a
              href={routeHref('/devices')}
              className="mx-4 mt-1 flex h-9 items-center justify-center rounded-[10px] text-callout text-text-3 transition-colors hover:bg-hover hover:text-text-2"
            >
              还有 {devices.length - top.length} 台
            </a>
          )}
        </div>
      )}
    </Card>
  )
}

function OverviewSkeleton() {
  return (
    <div className="space-y-4 sm:space-y-5" aria-busy="true" aria-label="正在加载">
      <div className="hidden space-y-2 lg:block">
        <Skeleton className="h-8 w-32" />
        <Skeleton className="h-4 w-40" />
      </div>
      <div className="h-[330px] animate-pulse rounded-hero bg-brand/90 lg:h-[310px]" />
      <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
        {Array.from({ length: 4 }).map((_, index) => (
          <div key={index} className="rounded-card border bg-surface p-5">
            <Skeleton className="h-3 w-16" />
            <Skeleton className="mt-3 h-7 w-24" />
            <Skeleton className="mt-2 h-3 w-20" />
          </div>
        ))}
      </div>
      <div className="grid gap-4 lg:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
        <div className="h-[310px] rounded-card border bg-surface p-5">
          <Skeleton className="h-4 w-24" />
          <Skeleton className="mt-6 h-[220px] w-full" />
        </div>
        <div className="h-[310px] rounded-card border bg-surface p-5">
          <Skeleton className="h-4 w-24" />
          <div className="mt-6 space-y-4">
            {Array.from({ length: 4 }).map((_, index) => (
              <div key={index} className="flex items-center gap-3">
                <Skeleton className="size-9 rounded-block" />
                <div className="flex-1 space-y-2">
                  <Skeleton className="h-3.5 w-28" />
                  <Skeleton className="h-3 w-20" />
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}
