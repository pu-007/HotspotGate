import { useCallback, useEffect, useState } from 'react'
import {
  Activity,
  ChevronDown,
  Loader2,
  LogOut,
  MonitorSmartphone,
  QrCode,
  SignalHigh,
  Wifi,
} from 'lucide-react'

import { AnimatedNumber } from '@/components/AnimatedNumber'
import { DeviceCard } from '@/components/DeviceCard'
import { DeviceEditDialog } from '@/components/DeviceEditDialog'
import { LoginScreen } from '@/components/LoginScreen'
import { HotspotSettingsDialog } from '@/components/HotspotSettingsDialog'
import { QuotaCard } from '@/components/QuotaCard'
import { SimCard } from '@/components/SimCard'
import { SimQuotaDialog } from '@/components/SimQuotaDialog'
import { SimUsageDialog } from '@/components/SimUsageDialog'
import { TrafficChart } from '@/components/TrafficChart'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from '@/components/ui/collapsible'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Separator } from '@/components/ui/separator'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useGateStream } from '@/hooks/useGateStream'
import {
  disableHotspot,
  restartHotspot,
  fetchAuthRequired,
  fetchState,
  logout,
  UnauthorizedError,
  fetchHistory,
  fetchUsage,
  RANGE_LABELS,
  type ClientInfo,
  type DeviceUsage,
  type SimInfo,
  type GateState,
  type TimeRange,
  type TrafficSeries,
} from '@/lib/api'
import { formatBytes, formatDuration, formatRate } from '@/lib/format'
import { cn } from '@/lib/utils'

const RANGES: TimeRange[] = ['1h', '6h', '24h', '7d', '30d']

export default function App() {
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [disabling, setDisabling] = useState(false)
  const [editing, setEditing] = useState<ClientInfo | null>(null)
  const [quotaSim, setQuotaSim] = useState<SimInfo | null>(null)
  const [usageSim, setUsageSim] = useState<SimInfo | null>(null)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [restartOpen, setRestartOpen] = useState(false)
  const [restarting, setRestarting] = useState(false)

  /**
   * 认证门。
   *
   * checking 阶段什么都不画：先问后台开没开访问控制，开了就再探一次会话是否还有效。
   * 少了这一步，页面会先闪一下登录框再被面板顶掉——已经登录过的人每次刷新都看一眼登录页。
   */
  const [gate, setGate] = useState<'checking' | 'login' | 'ready'>('checking')
  const [authRequired, setAuthRequired] = useState(false)

  useEffect(() => {
    let disposed = false
    void (async () => {
      try {
        const required = await fetchAuthRequired()
        if (disposed) return
        setAuthRequired(required)
        if (!required) {
          setGate('ready')
          return
        }
        // 开着访问控制：拉一次状态探会话，401 就是要登录
        await fetchState()
        if (!disposed) setGate('ready')
      } catch (e) {
        if (disposed) return
        // 除了 401 之外的错误（比如后台还没起来）不该把人挡在登录页，
        // 让面板自己去显示「连接不上后台」更准确
        setGate(e instanceof UnauthorizedError ? 'login' : 'ready')
      }
    })()
    return () => {
      disposed = true
    }
  }, [])

  // 任一弹窗开着就暂停实时刷新，把主线程留给动画
  const { state, error, live, refresh } = useGateStream(
    Boolean(editing) ||
      Boolean(quotaSim) ||
      Boolean(usageSim) ||
      confirmOpen ||
      settingsOpen ||
      restartOpen,
    {
      enabled: gate === 'ready',
      onUnauthorized: () => setGate('login'),
    },
  )

  const confirmDisable = async () => {
    setDisabling(true)
    try {
      await disableHotspot()
      setConfirmOpen(false)
      await refresh()
    } finally {
      setDisabling(false)
    }
  }

  /**
   * 重启热点。
   *
   * 请求发出去之后本机也会被踢下线，所以不等 refresh——那必然超时。
   * 关掉弹窗、让 SSE 自己重连回来就是最准的「好了」信号。
   */
  const confirmRestart = async () => {
    setRestarting(true)
    try {
      await restartHotspot()
      setRestartOpen(false)
    } catch {
      // 断连导致的失败是预期内的，热点该重开还是会重开
      setRestartOpen(false)
    } finally {
      setRestarting(false)
    }
  }

  const signOut = async () => {
    // 服务端作废失败也照样回登录页：本地已经不该再显示数据了
    await logout().catch(() => undefined)
    setGate('login')
  }

  if (gate === 'checking') {
    return <div className="mx-auto w-full max-w-3xl px-4 py-8 sm:px-6 sm:py-12" />
  }

  if (gate === 'login') {
    return (
      <div className="mx-auto w-full max-w-3xl px-4 py-8 sm:px-6 sm:py-12">
        <LoginScreen
          onSuccess={() => {
            setGate('ready')
            void refresh(true)
          }}
        />
      </div>
    )
  }

  return (
    <div className="mx-auto w-full max-w-3xl px-4 py-8 sm:px-6 sm:py-12">
      <Header state={state} live={live} canSignOut={authRequired} onSignOut={signOut} />

      {error && (
        <Alert variant="danger" className="hg-enter mb-5">
          <AlertTitle>连接不上后台</AlertTitle>
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}

      {state?.hotspot.error && !error && (
        <Alert variant="warning" className="hg-enter mb-5">
          <AlertTitle>热点报告了一个问题</AlertTitle>
          <AlertDescription>{state.hotspot.error}</AlertDescription>
        </Alert>
      )}

      {!state ? (
        <LoadingSkeleton />
      ) : (
        <div className="space-y-5">
          <SummaryCard state={state} />

          <Tabs defaultValue="overview" className="hg-enter" style={{ animationDelay: '80ms' }}>
            <TabsList>
              <TabsTrigger value="overview">
                <QrCode /> 概览
              </TabsTrigger>
              <TabsTrigger value="devices">
                <MonitorSmartphone /> 设备
                {state.clients.length > 0 && (
                  <span className="ml-0.5 text-xs opacity-60">{state.clients.length}</span>
                )}
              </TabsTrigger>
              <TabsTrigger value="traffic">
                <Activity /> 流量
              </TabsTrigger>
              <TabsTrigger value="sim">
                <SignalHigh /> SIM
                {state.sims.length > 1 && (
                  <span className="ml-0.5 text-xs opacity-60">{state.sims.length}</span>
                )}
              </TabsTrigger>
            </TabsList>

            <TabsContent value="overview" className="space-y-5">
              <ConnectionCard
                state={state}
                onRequestDisable={() => setConfirmOpen(true)}
                onRequestRestart={() => setRestartOpen(true)}
                onOpenSettings={() => setSettingsOpen(true)}
              />
              <QuotaCard quota={state.quota} onChanged={() => refresh(true)} />
            </TabsContent>

            <TabsContent value="devices">
              <DevicesPanel state={state} onEdit={setEditing} />
            </TabsContent>

            <TabsContent value="traffic">
              <TrafficPanel />
            </TabsContent>

            <TabsContent value="sim">
              <SimPanel
                state={state}
                onChanged={() => refresh(true)}
                onEditQuota={setQuotaSim}
                onEditUsage={setUsageSim}
              />
            </TabsContent>
          </Tabs>
        </div>
      )}

      <footer className="mt-10 text-center text-xs text-muted-foreground">
        SSID、密码与频段可在「热点设置」里改 · 每张 SIM 的流量上限在 SIM 标签页设置
      </footer>

      <DeviceEditDialog
        client={editing}
        onClose={() => setEditing(null)}
        onSaved={() => refresh(true)}
      />

      <SimQuotaDialog
        sim={quotaSim}
        onClose={() => setQuotaSim(null)}
        onSaved={() => refresh(true)}
      />

      <SimUsageDialog
        sim={usageSim}
        onClose={() => setUsageSim(null)}
        onSaved={() => refresh(true)}
      />

      {/* 首帧还没到时 state 是 null，此时也没有任何入口能打开这个弹窗 */}
      {state && (
        <HotspotSettingsDialog
          open={settingsOpen}
          hotspot={state.hotspot}
          onClose={() => setSettingsOpen(false)}
          onSaved={() => refresh(true)}
        />
      )}

      <Dialog open={restartOpen} onOpenChange={(open) => !restarting && setRestartOpen(open)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>重启热点？</DialogTitle>
            <DialogDescription>
              热点会关掉再开起来，所有设备断开后自动重连，这个页面会短暂打不开。
              配置不变，只是重开一次。
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setRestartOpen(false)} disabled={restarting}>
              取消
            </Button>
            <Button onClick={confirmRestart} disabled={restarting}>
              {restarting && <Loader2 className="size-4 animate-spin" />}
              重启热点
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={confirmOpen} onOpenChange={(open) => !disabling && setConfirmOpen(open)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>确定关闭热点？</DialogTitle>
            <DialogDescription>
              关闭热点将断开所有已连接设备，本页面也将无法访问。需要重新开启时，得在手机上操作。
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setConfirmOpen(false)} disabled={disabling}>
              取消
            </Button>
            <Button variant="destructive" onClick={confirmDisable} disabled={disabling}>
              {disabling && <Loader2 className="size-4 animate-spin" />}
              确认关闭
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}

function Header({
  state,
  live,
  canSignOut,
  onSignOut,
}: {
  state: GateState | null
  live: boolean
  canSignOut: boolean
  onSignOut: () => void
}) {
  const online = Boolean(state?.hotspot.enabled)
  const tone = !state ? 'bg-muted-foreground' : online ? 'bg-success' : 'bg-danger'
  const text = !state ? '连接中' : online ? '热点运行中' : '热点已关闭'

  return (
    <header className="hg-enter mb-6 flex flex-wrap items-center justify-between gap-3">
      <div className="flex items-center gap-2.5">
        <div className="flex size-9 items-center justify-center rounded-xl bg-primary text-primary-foreground">
          <Wifi className="size-[18px]" />
        </div>
        <div>
          <h1 className="text-[0.9375rem] font-semibold leading-tight tracking-tight">
            HotspotGate
          </h1>
          <p className="text-xs text-muted-foreground">热点门 · 局域网状态面板</p>
        </div>
      </div>

      <div className="flex items-center gap-2">
        <div className="inline-flex items-center gap-2 rounded-full border bg-card px-3 py-1.5">
          <span className={cn('size-[7px] rounded-full', tone, live && online && 'animate-pulse')} />
          <span className="text-xs">{text}</span>
        </div>
        {/* 没开访问控制时不显示——那种状态下压根没有「登录」这回事 */}
        {canSignOut && (
          <Button variant="ghost" size="sm" onClick={onSignOut}>
            <LogOut className="size-4" />
            退出
          </Button>
        )}
      </div>
    </header>
  )
}

/**
 * 核心读数：流量消耗、设备数、实时网速、运行时长。
 *
 * 累计流量给一个合计数就够；网速则分上下行——下载多快、上传占多少带宽是两件事。
 */
function SummaryCard({ state }: { state: GateState }) {
  const { traffic, hotspot } = state
  const total = traffic.totalRx + traffic.totalTx

  return (
    <Card className="hg-enter">
      <CardContent className="grid grid-cols-2 gap-5 p-5 sm:grid-cols-4">
        <div>
          <p className="text-xs text-muted-foreground">流量消耗</p>
          <p className="mt-1 text-2xl font-semibold tracking-tight">
            <AnimatedNumber value={total} format={formatBytes} />
          </p>
        </div>

        <div>
          <p className="text-xs text-muted-foreground">连接设备</p>
          <p className="mt-1 text-2xl font-semibold tracking-tight">
            <AnimatedNumber value={hotspot.clientCount} format={(v) => String(Math.round(v))} />
            <span className="ml-1 text-sm font-normal text-muted-foreground">台</span>
          </p>
        </div>

        <div>
          <p className="text-xs text-muted-foreground">实时网速</p>
          <div className="mt-1 space-y-0.5">
            <RateLine value={traffic.rxRate} arrow="↓" emphasized />
            <RateLine value={traffic.txRate} arrow="↑" />
          </div>
        </div>

        <div>
          <p className="text-xs text-muted-foreground">运行时长</p>
          <p className="mt-1 text-base font-medium tabular">
            <Uptime value={hotspot.uptimeMs} />
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">服务已连续运行</p>
        </div>
      </CardContent>
    </Card>
  )
}

/**
 * 秒针自己会走的运行时长。
 *
 * 服务端给的是采样那一刻的毫秒数，而状态几秒才推一次；直接渲染它，秒数就卡着三秒跳一格。
 * 这里以收到的值为基准，本地每秒往前推，下一帧状态到了再校准回去——
 * 秒针连续走，长期又不会跟服务端漂开。
 */
function Uptime({ value }: { value: number }) {
  const [display, setDisplay] = useState(value)

  useEffect(() => {
    setDisplay(value)
    if (value <= 0) return

    const receivedAt = performance.now()
    const id = window.setInterval(
      () => setDisplay(value + (performance.now() - receivedAt)),
      1000,
    )
    return () => window.clearInterval(id)
  }, [value])

  return <>{display > 0 ? formatDuration(display) : '—'}</>
}

/**
 * 一行网速读数。
 *
 * 这里刻意**不做数值滚动动画**。滚动那套适合单调累加的流量总量，
 * 而网速是几秒一采的瞬时值，可能 0 → 900KB/s → 0 来回跳；补间动画会一直在追一个
 * 还没追到就被换掉的目标，看着又飘又滞后。数值本身已经在服务端做过 EMA 平滑，
 * 这里只用一个极轻的提亮提示「它变了」，值直接落地。
 */
function RateLine({
  value,
  arrow,
  emphasized,
}: {
  value: number
  arrow: string
  emphasized?: boolean
}) {
  const text = formatRate(value)
  return (
    <p
      className={cn(
        'flex items-baseline gap-1.5',
        emphasized ? 'text-sm font-medium' : 'text-xs text-muted-foreground',
      )}
    >
      <span className={cn(emphasized && 'text-xs text-muted-foreground')}>{arrow}</span>
      {/* key 变化会重挂载这个节点，从而重放一次 hg-tick 提亮 */}
      <span key={text} className="hg-tick tabular">
        {text}
      </span>
    </p>
  )
}

/** 连接信息（二维码那块）默认展开，可以收起来给下面的内容让位。 */
function ConnectionCard({
  state,
  onRequestDisable,
  onRequestRestart,
  onOpenSettings,
}: {
  state: GateState
  onRequestDisable: () => void
  onRequestRestart: () => void
  onOpenSettings: () => void
}) {
  const [open, setOpen] = useState(true)
  const { hotspot } = state
  // SSID 或加密方式变了，二维码内容也变了，靠这个 key 让浏览器重新拉图
  const qrKey = `${hotspot.ssid}|${hotspot.security}`

  return (
    <Card>
      <Collapsible open={open} onOpenChange={setOpen}>
        <CollapsibleTrigger asChild>
          <button
            type="button"
            className="flex w-full items-center gap-3 p-5 text-left transition-colors hover:bg-accent/40"
          >
            <div className="flex-1 space-y-1">
              <CardTitle>连接信息</CardTitle>
              <CardDescription>
                {open ? '用相机扫码即可加入这个热点' : `${hotspot.ssid} · 点击展开二维码`}
              </CardDescription>
            </div>
            <ChevronDown
              className={cn(
                'size-4 shrink-0 text-muted-foreground transition-transform duration-300',
                open && 'rotate-180',
              )}
            />
          </button>
        </CollapsibleTrigger>

        <CollapsibleContent>
          <CardContent className="pt-0">
            <div className="flex flex-col gap-6 sm:flex-row sm:items-start">
              <div className="mx-auto shrink-0 sm:mx-0">
                {hotspot.enabled ? (
                  <img
                    src={`/api/qr.png?v=${encodeURIComponent(qrKey)}`}
                    alt={`连接 ${hotspot.ssid} 的二维码`}
                    className="rounded-xl border bg-card p-2"
                    style={{ width: 184, height: 184 }}
                  />
                ) : (
                  <div className="flex size-[184px] flex-col items-center justify-center gap-2 rounded-xl border border-dashed bg-muted/40 text-muted-foreground">
                    <QrCode className="size-6" />
                    <span className="text-xs">热点关闭时无法连接</span>
                  </div>
                )}
              </div>

              <div className="min-w-0 flex-1 space-y-0.5">
                <InfoRow label="网络名称" value={hotspot.ssid} />
                <Separator />
                <InfoRow label="加密方式" value={hotspot.security} />
                <Separator />
                <InfoRow label="频段" value={hotspot.band} />
                <Separator />
                <InfoRow label="网关地址" value={hotspot.gatewayIp ?? '—'} mono />
                <Separator />
                <InfoRow label="后台地址" value={hotspot.webUrl ?? '—'} mono />
              </div>
            </div>
          </CardContent>

          {/*
            关闭按钮单独占一行放在卡片底部。
            塞在右侧信息列下面的话，它既不跟二维码那列对齐、也不跟信息行对齐，
            会显得悬在半空；而且这是破坏性操作，本来就该和展示内容隔开。
          */}
          {hotspot.enabled && (
            <div className="flex flex-wrap justify-end gap-2 border-t px-5 py-3">
              <Button variant="outline" size="sm" onClick={onOpenSettings}>
                热点设置
              </Button>
              <Button variant="outline" size="sm" onClick={onRequestRestart}>
                重启热点
              </Button>
              <Button variant="outline" size="sm" onClick={onRequestDisable}>
                关闭热点
              </Button>
            </div>
          )}
        </CollapsibleContent>
      </Collapsible>
    </Card>
  )
}

function DevicesPanel({
  state,
  onEdit,
}: {
  state: GateState
  onEdit: (client: ClientInfo) => void
}) {
  const { clients, traffic } = state

  if (clients.length === 0) {
    return (
      <Card>
        <CardContent className="flex flex-col items-center gap-2 py-12 text-center">
          <div className="flex size-11 items-center justify-center rounded-xl bg-muted text-muted-foreground">
            <MonitorSmartphone className="size-5" />
          </div>
          <p className="text-sm font-medium">还没有设备连接</p>
          <p className="text-xs text-muted-foreground">扫描概览页的二维码即可加入</p>
        </CardContent>
      </Card>
    )
  }

  // 有分组的排在前面，同组内挨在一起，方便一眼看清归属
  const sorted = [...clients].sort((a, b) => {
    if (a.group === b.group) return a.ip.localeCompare(b.ip)
    if (!a.group) return 1
    if (!b.group) return -1
    return a.group.localeCompare(b.group)
  })

  return (
    <div className="space-y-3">
      {!traffic.perClientAvailable && (
        <Alert variant="warning">
          <AlertTitle>分设备流量暂不可用</AlertTitle>
          <AlertDescription>
            系统的转发硬件加速绕过了统计。要精确到每台设备，可在手机上打开「精确分设备流量」。
          </AlertDescription>
        </Alert>
      )}

      {sorted.map((client, index) => (
        <div
          key={client.id}
          className="hg-enter"
          style={{ animationDelay: `${Math.min(index * 60, 300)}ms` }}
        >
          <DeviceCard client={client} onEdit={onEdit} />
        </div>
      ))}
    </div>
  )
}

function SimPanel({
  state,
  onChanged,
  onEditQuota,
  onEditUsage,
}: {
  state: GateState
  onChanged: () => void
  onEditQuota: (sim: SimInfo) => void
  onEditUsage: (sim: SimInfo) => void
}) {
  if (state.sims.length === 0) {
    return (
      <Card>
        <CardContent className="flex flex-col items-center gap-2 py-12 text-center">
          <div className="flex size-11 items-center justify-center rounded-xl bg-muted text-muted-foreground">
            <SignalHigh className="size-5" />
          </div>
          <p className="text-sm font-medium">没有读到 SIM 卡</p>
          <p className="text-xs text-muted-foreground">确认卡已插好，且应用拿到了 root 权限</p>
        </CardContent>
      </Card>
    )
  }

  return (
    <div className="space-y-3">
      {state.sims.map((sim, index) => (
        <div
          key={sim.subId}
          className="hg-enter"
          style={{ animationDelay: `${Math.min(index * 60, 240)}ms` }}
        >
          <SimCard
            sim={sim}
            soleCard={state.sims.length === 1}
            onChanged={onChanged}
            onEditQuota={onEditQuota}
            onEditUsage={onEditUsage}
          />
        </div>
      ))}
    </div>
  )
}

function TrafficPanel() {
  const [range, setRange] = useState<TimeRange>('1h')
  const [series, setSeries] = useState<TrafficSeries | null>(null)
  const [usage, setUsage] = useState<DeviceUsage[]>([])
  const [loading, setLoading] = useState(true)

  const load = useCallback(async (target: TimeRange, signal?: AbortSignal) => {
    setLoading(true)
    try {
      const [history, byDevice] = await Promise.all([
        fetchHistory(target, undefined, signal),
        fetchUsage(target, signal),
      ])
      setSeries(history)
      setUsage(byDevice.devices)
    } catch {
      // 历史数据拉不到不影响其它面板，图表会显示空状态
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    void load(range, controller.signal)
    // 历史曲线变化慢，30 秒刷一次足够，不用跟着 SSE 每秒重画
    const timer = window.setInterval(() => void load(range), 30_000)
    return () => {
      controller.abort()
      window.clearInterval(timer)
    }
  }, [range, load])

  const maxTotal = Math.max(...usage.map((item) => item.total), 1)

  return (
    <div className="space-y-5">
      <Card>
        <CardHeader className="flex-row items-start justify-between gap-3 space-y-0">
          <div className="space-y-1">
            <CardTitle>流量趋势</CardTitle>
            <CardDescription>{RANGE_LABELS[range]}的消耗曲线</CardDescription>
          </div>
          {loading && <Loader2 className="size-4 animate-spin text-muted-foreground" />}
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="flex flex-wrap gap-1.5">
            {RANGES.map((item) => (
              <Button
                key={item}
                size="sm"
                variant={item === range ? 'secondary' : 'ghost'}
                onClick={() => setRange(item)}
              >
                {RANGE_LABELS[item].replace('最近 ', '')}
              </Button>
            ))}
          </div>

          <TrafficChart points={series?.points ?? []} bucketMs={series?.bucketMs ?? 60_000} />
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>设备用量排行</CardTitle>
          <CardDescription>{RANGE_LABELS[range]}内各设备的消耗</CardDescription>
        </CardHeader>
        <CardContent>
          {usage.length === 0 ? (
            <p className="py-6 text-center text-xs text-muted-foreground">
              这段时间还没有分设备数据
            </p>
          ) : (
            <div className="space-y-3">
              {usage.map((item) => (
                <div key={item.mac} className="space-y-1.5">
                  <div className="flex items-baseline justify-between gap-3">
                    <span className="truncate text-sm">{item.name}</span>
                    <span className="shrink-0 text-sm font-medium tabular">
                      {formatBytes(item.total)}
                    </span>
                  </div>
                  <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted">
                    <div
                      className="h-full rounded-full bg-foreground transition-[width] duration-700 ease-out"
                      style={{ width: `${Math.max((item.total / maxTotal) * 100, 2)}%` }}
                    />
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  )
}

function InfoRow({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div className="flex items-center justify-between gap-4 py-2.5">
      <span className="shrink-0 text-xs text-muted-foreground">{label}</span>
      <span className={cn('truncate text-sm font-medium', mono && 'font-mono text-xs tabular')}>
        {value}
      </span>
    </div>
  )
}

function LoadingSkeleton() {
  return (
    <div className="space-y-5">
      <Card>
        <CardContent className="grid grid-cols-3 gap-5 p-5">
          {Array.from({ length: 3 }).map((_, index) => (
            <div key={index} className="space-y-2">
              <Skeleton className="h-3 w-16" />
              <Skeleton className="h-7 w-20" />
            </div>
          ))}
        </CardContent>
      </Card>
      <Card>
        <CardHeader>
          <Skeleton className="h-4 w-24" />
          <Skeleton className="h-3 w-40" />
        </CardHeader>
        <CardContent className="flex flex-col gap-6 sm:flex-row">
          <Skeleton className="mx-auto size-[184px] rounded-xl sm:mx-0" />
          <div className="flex-1 space-y-3">
            {Array.from({ length: 5 }).map((_, index) => (
              <Skeleton key={index} className="h-8 w-full" />
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  )
}
