import type { ReactNode } from 'react'
import { ChevronRight } from 'lucide-react'

import { riseDelay } from '@/components/ui/card'
import { cn } from '@/lib/utils'

/**
 * 统计格：caption 标签 → metric 数值 → caption 说明，可选底部 4px 进度条。
 * 给了 href 就整格可点，右上角出一个淡淡的箭头。
 */
export function StatTile({
  label,
  icon,
  value,
  caption,
  footer,
  href,
  rise,
  className,
}: {
  label: string
  icon?: ReactNode
  value: ReactNode
  caption?: ReactNode
  footer?: ReactNode
  href?: string
  rise?: number
  className?: string
}) {
  const body = (
    <>
      <div className="flex items-center justify-between gap-2">
        <span className="flex min-w-0 items-center gap-1.5 text-caption text-text-3">
          {icon && <span className="shrink-0 text-text-4 [&_svg]:size-3.5">{icon}</span>}
          <span className="truncate">{label}</span>
        </span>
        {href && (
          <ChevronRight className="size-4 shrink-0 text-text-4 transition-[translate,color] duration-(--duration-base) group-hover:translate-x-0.5 group-hover:text-text-3" />
        )}
      </div>
      <div className="mt-2 text-metric text-text">{value}</div>
      {caption && <div className="mt-1 truncate text-caption text-text-3">{caption}</div>}
      {footer && <div className="mt-3">{footer}</div>}
    </>
  )

  const classes = cn(
    'hg-rise group block min-w-0 rounded-card border bg-surface p-4 shadow-card sm:p-5',
    href && 'hg-press transition-colors hover:border-border-strong hover:bg-hover',
    className,
  )
  const style = rise !== undefined ? riseDelay(rise) : undefined

  if (href) {
    return (
      <a href={href} className={classes} style={style}>
        {body}
      </a>
    )
  }
  return (
    <div className={classes} style={style}>
      {body}
    </div>
  )
}

/** 数值 + 小两档、淡一档的单位。 */
export function Metric({ value, unit }: { value: ReactNode; unit?: ReactNode }) {
  return (
    <span className="tabular-nums">
      {value}
      {unit && <span className="ml-1 text-[15px] font-medium text-text-3">{unit}</span>}
    </span>
  )
}
