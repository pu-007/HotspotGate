import type { ComponentProps, ReactNode } from 'react'
import { CircleAlert, CircleCheck, Info, TriangleAlert } from 'lucide-react'

import { cn } from '@/lib/utils'

type Tone = 'info' | 'success' | 'warning' | 'danger'

const BANNER_TONES: Record<Tone, { box: string; icon: string; Icon: typeof Info }> = {
  info: { box: 'bg-accent-soft text-accent-text', icon: 'text-accent', Icon: Info },
  success: { box: 'bg-success-soft text-success-text', icon: 'text-success', Icon: CircleCheck },
  warning: { box: 'bg-warning-soft text-warning-text', icon: 'text-warning', Icon: TriangleAlert },
  danger: { box: 'bg-danger-soft text-danger-text', icon: 'text-danger', Icon: CircleAlert },
}

/**
 * 横幅：圆角 16，soft 底 + 同色系图标与文字，可带一个行内按钮。
 * 宽屏按钮靠右，窄屏按钮落到文字下面。
 */
export function Banner({
  tone = 'info',
  title,
  description,
  action,
  icon,
  className,
}: {
  tone?: Tone
  title: ReactNode
  description?: ReactNode
  action?: ReactNode
  icon?: ReactNode
  className?: string
}) {
  const style = BANNER_TONES[tone]
  return (
    <div
      role={tone === 'danger' || tone === 'warning' ? 'alert' : 'status'}
      className={cn(
        'flex flex-col gap-3 rounded-banner px-4 py-3.5 sm:flex-row sm:items-center',
        style.box,
        className,
      )}
    >
      <div className="flex min-w-0 flex-1 gap-3">
        <span className={cn('mt-0.5 shrink-0 [&_svg]:size-[18px]', style.icon)}>
          {icon ?? <style.Icon />}
        </span>
        <div className="min-w-0">
          <p className="text-[13px] font-semibold leading-5">{title}</p>
          {description && <p className="mt-0.5 text-callout opacity-85">{description}</p>}
        </div>
      </div>
      {action && <div className="flex shrink-0 gap-2 pl-[30px] sm:pl-0">{action}</div>}
    </div>
  )
}

/** 空状态：56 圆形图标底 + 标题 + 一句说明 + 可选按钮。空状态是邀请不是道歉。 */
export function EmptyState({
  icon,
  title,
  description,
  action,
  className,
}: {
  icon: ReactNode
  title: ReactNode
  description?: ReactNode
  action?: ReactNode
  className?: string
}) {
  return (
    <div className={cn('flex flex-col items-center px-6 py-12 text-center', className)}>
      <div className="flex size-14 items-center justify-center rounded-full bg-sunken text-text-3 [&_svg]:size-6">
        {icon}
      </div>
      <p className="mt-4 text-h3 text-text">{title}</p>
      {description && <p className="mt-1 max-w-[300px] text-callout text-text-3">{description}</p>}
      {action && <div className="mt-5">{action}</div>}
    </div>
  )
}

type BadgeTone = 'neutral' | 'accent' | 'success' | 'warning' | 'danger' | 'outline'

const BADGE_TONES: Record<BadgeTone, string> = {
  neutral: 'bg-sunken text-text-2',
  accent: 'bg-accent-soft text-accent-text',
  success: 'bg-success-soft text-success-text',
  warning: 'bg-warning-soft text-warning-text',
  danger: 'bg-danger-soft text-danger-text',
  outline: 'border border-border-strong text-text-2',
}

/** 胶囊标签：全圆角、12px。 */
export function Badge({
  tone = 'neutral',
  className,
  ...props
}: ComponentProps<'span'> & { tone?: BadgeTone }) {
  return (
    <span
      className={cn(
        'inline-flex h-[22px] shrink-0 items-center gap-1 whitespace-nowrap rounded-full px-2 text-[12px] font-medium leading-none',
        '[&_svg]:size-3',
        BADGE_TONES[tone],
        className,
      )}
      {...props}
    />
  )
}

export function Skeleton({ className, ...props }: ComponentProps<'div'>) {
  return <div className={cn('animate-pulse rounded-[8px] bg-sunken', className)} {...props} />
}

/**
 * 状态点。breathing 时外圈呼吸扩散（2s 循环），用于「运行中」。
 */
export function StatusDot({
  tone = 'live',
  breathing = false,
  className,
}: {
  tone?: 'live' | 'idle' | 'warning' | 'danger' | 'accent'
  breathing?: boolean
  className?: string
}) {
  const color = {
    live: 'bg-live',
    idle: 'bg-text-4',
    warning: 'bg-warning',
    danger: 'bg-danger',
    accent: 'bg-accent',
  }[tone]
  return (
    <span
      aria-hidden
      data-breathing={breathing}
      className={cn('hg-live-dot size-2', color, className)}
    />
  )
}

export function Spinner({ className }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      className={cn('size-4 animate-spin', className)}
      aria-hidden
    >
      <circle cx="12" cy="12" r="9" stroke="currentColor" strokeOpacity="0.2" strokeWidth="2.5" />
      <path d="M21 12a9 9 0 0 0-9-9" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
    </svg>
  )
}
