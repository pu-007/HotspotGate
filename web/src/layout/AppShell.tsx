import { useEffect, useState, type ReactNode } from 'react'
import { CardSim, ChartSpline, Gauge, LogOut, Monitor, MonitorSmartphone, Moon, Settings, Sun } from 'lucide-react'

import { useGate } from '@/app/gate'
import { LogoMark, Wordmark } from '@/components/Brand'
import { Button } from '@/components/ui/button'
import { Spinner, StatusDot } from '@/components/ui/feedback'
import { SegmentedControl } from '@/components/ui/segmented'
import { routeHref, type Route } from '@/hooks/useHashRoute'
import type { GateState } from '@/lib/api'
import { setThemePreference, useThemePreference, type ThemePreference } from '@/lib/theme'
import { cn } from '@/lib/utils'

const NAV: Array<{ route: Route; label: string; icon: typeof Gauge }> = [
  { route: '/', label: '概览', icon: Gauge },
  { route: '/devices', label: '设备', icon: MonitorSmartphone },
  { route: '/traffic', label: '流量', icon: ChartSpline },
  { route: '/sim', label: 'SIM', icon: CardSim },
  { route: '/settings', label: '设置', icon: Settings },
]

/**
 * 页面骨架。
 * ≥1024px：左侧固定侧边栏 248px（Logo、导航、底部热点状态小卡 + 外观 + 退出登录），内容区最大宽 1180px。
 * <1024px：顶栏（Logo + 状态胶囊）+ 底部 Tab 栏。
 */
export function AppShell({ route, children }: { route: Route; children: ReactNode }) {
  return (
    <div className="min-h-dvh lg:pl-[248px]">
      <Sidebar route={route} />
      <TopBar />
      <main
        id="main"
        className={cn(
          'mx-auto w-full max-w-[1180px] px-4 pt-3 sm:px-6 lg:px-8 lg:pb-14 lg:pt-8',
          'pb-[calc(88px+env(safe-area-inset-bottom))]',
        )}
      >
        {children}
      </main>
      <BottomTabs route={route} />
    </div>
  )
}

function useStatus(state: GateState | null, live: boolean, error: string | null) {
  if (!state) return { tone: 'idle' as const, text: error ? '连不上' : '连接中', breathing: false, spinner: !error }
  if (error) return { tone: 'warning' as const, text: '重连中', breathing: false, spinner: true }
  if (state.hotspot.busy) return { tone: 'warning' as const, text: '处理中', breathing: false, spinner: true }
  if (!state.hotspot.enabled) return { tone: 'idle' as const, text: '已关闭', breathing: false, spinner: false }
  return { tone: 'live' as const, text: '运行中', breathing: live, spinner: false }
}

function simNeedsAttention(state: GateState | null) {
  return Boolean(
    state?.sims.some(
      (sim) =>
        sim.breached ||
        sim.radioDegraded ||
        sim.weakOn5g ||
        // 数据卡没注册上网络，热点就没有外网了
        (sim.isDefaultData && sim.inService === false),
    ),
  )
}

function Sidebar({ route }: { route: Route }) {
  const { state, live, error, authEnabled, signOut } = useGate()
  const status = useStatus(state, live, error)
  const online = state?.clients.length ?? 0

  return (
    <aside className="fixed inset-y-0 left-0 z-30 hidden w-[248px] flex-col border-r bg-bg px-4 pb-4 pt-6 lg:flex">
      <a href={routeHref('/')} className="rounded-[10px] px-2 focus-visible:outline-offset-4" aria-label="HotspotGate 概览">
        <Wordmark />
      </a>

      <nav aria-label="主导航" className="mt-8 flex flex-col gap-1">
        {NAV.map(({ route: target, label, icon: Icon }) => {
          const active = route === target
          return (
            <a
              key={target}
              href={routeHref(target)}
              aria-current={active ? 'page' : undefined}
              className={cn(
                'hg-press flex h-10 items-center gap-3 rounded-[11px] px-3 text-[14px] font-medium',
                active
                  ? 'bg-surface text-text shadow-card ring-1 ring-border'
                  : 'text-text-2 hover:bg-sunken/70 hover:text-text',
              )}
            >
              <Icon className={cn('size-[18px] shrink-0', active ? 'text-accent' : 'text-text-3')} />
              <span className="flex-1">{label}</span>
              {target === '/devices' && online > 0 && (
                <span className="text-caption tabular-nums text-text-3">{online}</span>
              )}
              {target === '/sim' && simNeedsAttention(state) && (
                <span className="size-1.5 rounded-full bg-warning" aria-label="有需要处理的提醒" />
              )}
            </a>
          )
        })}
      </nav>

      <div className="mt-auto space-y-3">
        <div className="rounded-[14px] border bg-surface p-3.5 shadow-card">
          <p className="flex items-center gap-2 text-caption font-medium text-text-2">
            {status.spinner ? <Spinner className="size-3 text-warning" /> : <StatusDot tone={status.tone} breathing={status.breathing} />}
            {status.text}
          </p>
          <p className="mt-2 truncate text-h3 text-text">{state?.hotspot.ssid || 'HotspotGate'}</p>
          <p className="mt-0.5 truncate text-caption text-text-3">
            {state?.hotspot.enabled
              ? `${state.hotspot.band} · ${online} 台在线`
              : state
                ? '开启后设备才能连接'
                : '正在连接手机'}
          </p>
        </div>

        <div className="flex items-center justify-between gap-2 px-0.5">
          <ThemeToggle compact />
          {authEnabled && (
            <Button variant="ghost" size="sm" icon={<LogOut />} onClick={() => void signOut()} aria-label="退出登录">
              退出
            </Button>
          )}
        </div>
      </div>
    </aside>
  )
}

function TopBar() {
  const { state, live, error } = useGate()
  const status = useStatus(state, live, error)
  const [scrolled, setScrolled] = useState(false)

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 4)
    onScroll()
    window.addEventListener('scroll', onScroll, { passive: true })
    return () => window.removeEventListener('scroll', onScroll)
  }, [])

  return (
    <header
      className={cn(
        'sticky top-0 z-30 border-b pt-[env(safe-area-inset-top)] transition-[background-color,border-color] duration-(--duration-base) lg:hidden',
        scrolled ? 'border-border bg-bg/85 backdrop-blur-xl backdrop-saturate-150' : 'border-transparent bg-bg',
      )}
    >
      <div className="mx-auto flex h-14 max-w-[1180px] items-center justify-between gap-3 px-4 sm:px-6">
        <a href={routeHref('/')} className="flex items-center gap-2.5 rounded-[10px]" aria-label="HotspotGate 概览">
          <LogoMark className="size-7 rounded-[9px]" />
          <span className="text-[15px] font-semibold tracking-[-0.01em] text-text">HotspotGate</span>
        </a>
        <span className="inline-flex h-7 items-center gap-1.5 rounded-full border bg-surface px-2.5 text-caption font-medium text-text-2 shadow-card">
          {status.spinner ? <Spinner className="size-3 text-warning" /> : <StatusDot tone={status.tone} breathing={status.breathing} className="size-1.5" />}
          {status.text}
        </span>
      </div>
    </header>
  )
}

function BottomTabs({ route }: { route: Route }) {
  const { state } = useGate()
  const index = Math.max(0, NAV.findIndex((item) => item.route === route))

  return (
    <nav
      aria-label="主导航"
      className="fixed inset-x-0 bottom-0 z-30 border-t bg-surface/90 pb-[env(safe-area-inset-bottom)] backdrop-blur-xl backdrop-saturate-150 lg:hidden"
    >
      <div className="relative mx-auto flex h-[60px] max-w-[560px]">
        {/* 选中项上方的小指示条，在选项间滑动 */}
        <span
          aria-hidden
          className="hg-motion-safe-transition absolute top-0 h-[3px] w-7 rounded-b-full bg-nav-active transition-[left] duration-(--duration-slow) ease-emphasized"
          style={{ left: `calc(${(index + 0.5) * (100 / NAV.length)}% - 14px)` }}
        />
        {NAV.map(({ route: target, label, icon: Icon }) => {
          const active = route === target
          return (
            <a
              key={target}
              href={routeHref(target)}
              aria-current={active ? 'page' : undefined}
              className={cn(
                'relative flex flex-1 flex-col items-center justify-center gap-1 text-[11px] font-medium transition-colors duration-(--duration-fast)',
                'focus-visible:-outline-offset-4',
                active ? 'text-nav-active' : 'text-text-3 active:text-text-2',
              )}
            >
              <Icon className={cn('size-[22px]', active && '[stroke-width:2]')} />
              {label}
              {target === '/sim' && simNeedsAttention(state) && (
                <span className="absolute right-[calc(50%-17px)] top-2.5 size-1.5 rounded-full bg-warning ring-2 ring-surface" />
              )}
            </a>
          )
        })}
      </div>
    </nav>
  )
}

const THEME_OPTIONS: Array<{ value: ThemePreference; label: string; icon: typeof Sun }> = [
  { value: 'system', label: '跟随系统', icon: Monitor },
  { value: 'light', label: '浅色', icon: Sun },
  { value: 'dark', label: '深色', icon: Moon },
]

/** 外观三态。compact 只显示图标（侧边栏底部），否则带文字（设置页）。 */
export function ThemeToggle({
  compact = false,
  fullWidth = false,
  stretchOnMobile = false,
}: {
  compact?: boolean
  fullWidth?: boolean
  stretchOnMobile?: boolean
}) {
  const preference = useThemePreference()
  return (
    <SegmentedControl
      ariaLabel="外观"
      value={preference}
      onChange={setThemePreference}
      size={compact ? 'sm' : 'md'}
      fullWidth={fullWidth}
      stretchOnMobile={stretchOnMobile}
      options={THEME_OPTIONS.map(({ value, label, icon: Icon }) => ({
        value,
        ariaLabel: compact ? label : undefined,
        label: compact ? (
          <Icon />
        ) : (
          <>
            <Icon />
            {label}
          </>
        ),
      }))}
    />
  )
}
