import { useState } from 'react'
import {
  ArrowDown,
  ArrowUp,
  Copy,
  Ellipsis,
  Globe,
  Power,
  QrCode,
  RotateCw,
  Settings2,
  Users,
  WifiOff,
} from 'lucide-react'

import { useGate, useTickingUptime } from '@/app/gate'
import { LiveWave } from '@/components/LiveWave'
import { RollingNumber } from '@/components/RollingNumber'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Spinner, StatusDot } from '@/components/ui/feedback'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/menu'
import { Sheet } from '@/components/ui/sheet'
import { useToast } from '@/components/ui/toast'
import { navigate, routeHref } from '@/hooks/useHashRoute'
import { disableHotspot, enableHotspot, restartHotspot, type GateState } from '@/lib/api'
import { copyText } from '@/lib/clipboard'
import { formatDuration, formatRate, stripProtocol } from '@/lib/format'
import { cn } from '@/lib/utils'

/** 右上角的光晕：glow 色 18%，半径约卡片宽度 70%，给深色块一点质感。 */
function Glow() {
  return (
    <span
      aria-hidden
      className="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_100%_0%,color-mix(in_oklab,var(--color-glow)_18%,transparent),transparent_70%)]"
    />
  )
}

const HERO_SHELL = 'relative isolate overflow-hidden rounded-hero bg-brand text-on-brand shadow-hero'

/**
 * 英雄卡：打开就知道三件事——热点开着没有、现在多快、谁在用。
 * 全屏唯一的深色大色块。
 */
export function HeroCard({ state, className }: { state: GateState; className?: string }) {
  if (!state.hotspot.enabled) return <HeroClosed state={state} className={className} />
  return <HeroLive state={state} className={className} />
}

function HeroLive({ state, className }: { state: GateState; className?: string }) {
  const { hotspot, traffic } = state
  const [qrOpen, setQrOpen] = useState(false)
  const toast = useToast()
  const { serverNow } = useGate()
  const address = hotspot.domainUrl ?? hotspot.webUrl
  const online = state.clients.length || hotspot.clientCount

  const copyAddress = async () => {
    if (!address) return
    const ok = await copyText(address)
    toast(ok ? '已复制' : '复制没成功，长按地址手动复制', { tone: ok ? 'success' : 'error' })
  }

  return (
    <section aria-label="热点状态" className={cn(HERO_SHELL, className)}>
      <Glow />
      <div className="relative p-5 sm:p-7">
        {/* 状态行 + 菜单：横跨整张卡 */}
        <div className="flex items-center justify-between gap-3">
          <StatusLine state={state} />
          <HeroMenu />
        </div>

        <div className="mt-3 grid gap-8 lg:grid-cols-[minmax(0,1fr)_auto] lg:gap-12">
          <div className="min-w-0">
            <p className="truncate text-h2 text-on-brand" title={hotspot.ssid}>
              {hotspot.ssid}
            </p>

            <div className="mt-5">
              <p className="text-caption text-on-brand-2">实时网速</p>
              <div className="mt-1 flex items-center gap-2" aria-live="off">
                <ArrowDown className="size-6 shrink-0 text-glow [stroke-width:2.25]" aria-hidden />
                <span className="sr-only">下行</span>
                {/* 读数逐位滚动（里程表），只有变了的那一位动 */}
                <RollingNumber
                  value={traffic.rxRate}
                  format={formatRate}
                  className="text-display"
                  unitClassName="ml-2 text-h2 font-medium text-on-brand-2"
                />
              </div>
              <p className="mt-1.5 flex items-center gap-1.5 text-callout text-on-brand-2">
                <ArrowUp className="size-3.5 shrink-0" aria-hidden />
                <span className="sr-only">上行</span>
                <RollingNumber value={traffic.txRate} format={formatRate} unitClassName="ml-1" />
                <span className="text-on-brand-2/70">上行</span>
              </p>
            </div>

            <LiveWave rates={state.rates} serverNow={serverNow} className="mt-5" />

            <div className="mt-5 flex flex-wrap items-center gap-2">
              {address && (
                <Chip onClick={copyAddress} aria-label={`复制后台地址 ${address}`}>
                  <Globe className="size-[15px] text-on-brand-2" />
                  <span className="font-mono text-[12.5px] tracking-tight">{stripProtocol(address)}</span>
                  <Copy className="size-3.5 text-on-brand-2" />
                </Chip>
              )}
              <Chip as="a" href={routeHref('/devices')} aria-label={`${online} 台设备在线，查看设备`}>
                <Users className="size-[15px] text-on-brand-2" />
                <span>
                  <span className="tabular-nums">{online}</span> 台在线
                </span>
              </Chip>
              <Chip onClick={() => setQrOpen(true)} className="max-sm:w-8 max-sm:px-0 lg:hidden" aria-label="显示 Wi-Fi 二维码">
                <QrCode className="size-[15px] shrink-0 text-on-brand-2" />
                <span className="max-sm:sr-only">扫码加入</span>
              </Chip>
            </div>
          </div>

          <div className="hidden lg:flex lg:flex-col lg:items-center lg:justify-center lg:pr-1">
            <WifiQr ssid={hotspot.ssid} security={hotspot.security} size={148} />
            <p className="mt-3 max-w-[180px] truncate text-callout font-medium text-on-brand">
              {hotspot.ssid}
            </p>
            <p className="text-caption text-on-brand-2">扫码连接热点</p>
          </div>
        </div>
      </div>

      <Sheet open={qrOpen} onOpenChange={setQrOpen} title="Wi-Fi 二维码">
        <div className="flex flex-col items-center px-6 pb-[max(28px,env(safe-area-inset-bottom))] pt-4 text-center">
          <p className="text-h2 text-text">扫码加入热点</p>
          <p className="mt-1 text-callout text-text-3">让对方用相机扫一下就能连上</p>
          <div className="mt-6 rounded-[22px] border bg-white p-4 shadow-card">
            <WifiQr ssid={hotspot.ssid} security={hotspot.security} size={208} bare />
          </div>
          <p className="mt-4 text-h3 text-text">{hotspot.ssid}</p>
          <p className="text-caption text-text-3">
            {hotspot.security} · {hotspot.band}
          </p>
        </div>
      </Sheet>
    </section>
  )
}

/** 呼吸点 + 运行中 · 频段 · 运行时长 */
function StatusLine({ state }: { state: GateState }) {
  const { hotspot } = state
  const uptime = useTickingUptime(hotspot.uptimeMs, 15_000)
  return (
    <p className="flex min-w-0 items-center gap-2 text-callout">
      {hotspot.busy ? (
        <Spinner className="size-3.5 text-glow" />
      ) : (
        <StatusDot tone="live" breathing />
      )}
      <span className="min-w-0 truncate">
        <span className="font-medium text-on-brand">{hotspot.busy ? '正在处理' : '运行中'}</span>
        {[hotspot.band, uptime > 0 ? `已运行 ${formatDuration(uptime)}` : null]
          .filter(Boolean)
          .map((part, index) => (
            <span key={index} className="text-on-brand-2">
              <span aria-hidden className="mx-1.5 opacity-50">
                ·
              </span>
              {part}
            </span>
          ))}
      </span>
    </p>
  )
}

function HeroMenu() {
  const confirm = useConfirm()
  const toast = useToast()
  const { refresh } = useGate()

  const restart = () =>
    confirm({
      title: '重启热点？',
      description: '热点会关掉再开，设备断开后自动重连。这个页面会断开一小会儿，连回来就恢复。',
      confirmLabel: '重启热点',
      action: async () => {
        try {
          await restartHotspot()
        } catch {
          // 请求发出去本机也会被踢下线，断连导致的失败是预期内的，热点照样会重开
        }
        toast('热点正在重启，稍后自动重连')
      },
    })

  const disable = () =>
    confirm({
      title: '关闭热点？',
      description: '所有设备会立刻断开，这个页面也会打不开。要再开启，得回到手机上操作。',
      confirmLabel: '关闭热点',
      tone: 'danger',
      action: async () => {
        await disableHotspot()
        toast('热点已关闭')
        void refresh(true)
      },
    })

  return (
    <DropdownMenu modal={false}>
      <DropdownMenuTrigger asChild>
        <Button variant="glass" size="icon-sm" aria-label="更多操作" className="-my-1 -mr-1 shrink-0">
          <Ellipsis />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent>
        <DropdownMenuItem icon={<Settings2 />} onSelect={() => navigate('/settings')}>
          热点设置
        </DropdownMenuItem>
        <DropdownMenuItem icon={<RotateCw />} onSelect={() => void restart()}>
          重启热点
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem icon={<Power />} tone="danger" onSelect={() => void disable()}>
          关闭热点
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  )
}

function HeroClosed({ state, className }: { state: GateState; className?: string }) {
  const { hotspot } = state
  const toast = useToast()
  const { refresh } = useGate()
  const [pending, setPending] = useState(false)
  const busy = pending || hotspot.busy

  const enable = async () => {
    setPending(true)
    try {
      await enableHotspot()
      toast('正在开启热点')
      await refresh(true)
    } catch (e) {
      toast(e instanceof Error ? e.message : '没能开启热点', { tone: 'error' })
    } finally {
      setPending(false)
    }
  }

  return (
    <section aria-label="热点状态" className={cn(HERO_SHELL, className)}>
      <Glow />
      <div className="relative flex flex-col gap-6 p-6 sm:flex-row sm:items-center sm:p-8">
        <span className="flex size-14 shrink-0 items-center justify-center rounded-[18px] bg-white/10 ring-1 ring-white/10">
          <WifiOff className="size-6 text-on-brand-2" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="flex items-center gap-2 text-callout text-on-brand-2">
            <StatusDot tone="idle" className="bg-on-brand-2/60" />
            {hotspot.ssid || '热点'}
          </p>
          <p className="mt-1 text-[26px] font-semibold leading-8 tracking-[-0.01em]">
            {busy ? '正在开启热点' : '热点已关闭'}
          </p>
          <p className="mt-1 text-callout text-on-brand-2">
            {busy ? '稍等几秒，设备会自动连回来' : '设备暂时连不上，开启后会自动恢复'}
          </p>
        </div>
        <Button
          variant="inverse"
          size="lg"
          icon={<Power />}
          loading={busy}
          onClick={enable}
          className="h-11 self-start px-5 sm:self-center"
        >
          开启热点
        </Button>
      </div>
    </section>
  )
}

/** 品牌底上的小胶囊：半透明白底，能点。 */
function Chip({
  as = 'button',
  className,
  children,
  ...props
}: {
  as?: 'button' | 'a'
  className?: string
  children: React.ReactNode
  onClick?: () => void
  href?: string
  'aria-label'?: string
}) {
  const classes = cn(
    'hg-press inline-flex h-8 items-center gap-1.5 rounded-full bg-white/10 px-3 text-[13px] font-medium text-on-brand',
    'ring-1 ring-inset ring-white/8 hover:bg-white/16 focus-visible:outline-glow',
    className,
  )
  if (as === 'a') {
    return (
      <a className={classes} {...props}>
        {children}
      </a>
    )
  }
  return (
    <button type="button" className={classes} {...props}>
      {children}
    </button>
  )
}

/** Wi-Fi 二维码：白色圆角底。SSID 或加密方式变了，二维码内容也变了，靠 v 参数让浏览器重拉。 */
export function WifiQr({
  ssid,
  security,
  size,
  bare = false,
}: {
  ssid: string
  security: string
  size: number
  bare?: boolean
}) {
  const image = (
    <img
      src={`/api/qr.png?v=${encodeURIComponent(`${ssid}|${security}`)}`}
      alt={`扫码连接 ${ssid}`}
      width={size}
      height={size}
      className="block select-none"
      style={{ width: size, height: size }}
      draggable={false}
    />
  )
  if (bare) return image
  return (
    <div className="rounded-[18px] bg-white p-3 shadow-[0_14px_30px_-14px_rgb(0_0_0/0.5)]">{image}</div>
  )
}
