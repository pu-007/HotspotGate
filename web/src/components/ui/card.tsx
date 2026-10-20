import type { ComponentProps, CSSProperties, ReactNode } from 'react'

import { cn } from '@/lib/utils'

/**
 * 卡片：surface 底 + 1px 描边 + 极轻投影，圆角 18。
 * `rise` 给首屏入场动画的序号（错开 40ms，最多 6 个）。
 */
export function Card({
  className,
  rise,
  style,
  ...props
}: ComponentProps<'div'> & { rise?: number }) {
  return (
    <div
      className={cn(
        'rounded-card border bg-surface shadow-card',
        rise !== undefined && 'hg-rise',
        className,
      )}
      style={rise !== undefined ? { ...riseDelay(rise), ...style } : style}
      {...props}
    />
  )
}

export function riseDelay(index: number): CSSProperties {
  return { animationDelay: `${Math.min(index, 6) * 40}ms` }
}

export function CardHeader({
  title,
  description,
  actions,
  className,
}: {
  title: ReactNode
  description?: ReactNode
  actions?: ReactNode
  className?: string
}) {
  return (
    <div className={cn('flex items-start justify-between gap-4 px-5 pt-5', className)}>
      <div className="min-w-0">
        <h2 className="text-h3 text-text">{title}</h2>
        {description && <p className="mt-0.5 text-caption text-text-3">{description}</p>}
      </div>
      {actions && <div className="flex shrink-0 items-center gap-2">{actions}</div>}
    </div>
  )
}
