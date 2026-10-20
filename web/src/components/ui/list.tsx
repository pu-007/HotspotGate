import type { ReactNode } from 'react'
import { ChevronRight } from 'lucide-react'

import { cn } from '@/lib/utils'

/**
 * 设置页的分组列表（iOS 式）：组标题 → 圆角分组卡 → 组脚注。
 * 行高 52，左侧 32 彩色图标块（圆角 9，白色图标），行间分隔线从文字起始处开始。
 */
export function ListGroup({
  title,
  footer,
  children,
  className,
  style,
}: {
  title?: ReactNode
  footer?: ReactNode
  children: ReactNode
  className?: string
  style?: React.CSSProperties
}) {
  return (
    <section className={cn('hg-rise', className)} style={style}>
      {title && <h2 className="mb-2 px-1 text-[13px] font-medium text-text-3">{title}</h2>}
      <div className="overflow-hidden rounded-card border bg-surface shadow-card">{children}</div>
      {footer && <p className="mt-2 px-1 text-caption text-text-3">{footer}</p>}
    </section>
  )
}

/** 图标块配色。固定饱和色，深浅主题下白色图标都看得清。 */
export type IconTone =
  | 'brand'
  | 'accent'
  | 'green'
  | 'orange'
  | 'red'
  | 'indigo'
  | 'sky'
  | 'teal'
  | 'amber'
  | 'slate'
  | 'violet'

const ICON_TONES: Record<IconTone, string> = {
  brand: 'bg-brand',
  accent: 'bg-[#0e7490]',
  green: 'bg-[#16a34a]',
  orange: 'bg-[#ea7a0c]',
  red: 'bg-[#dc3b2f]',
  indigo: 'bg-[#4f46e5]',
  sky: 'bg-[#0284c7]',
  teal: 'bg-[#0f9488]',
  amber: 'bg-[#ca8a04]',
  slate: 'bg-[#64748b]',
  violet: 'bg-[#8b5cf6]',
}

export function IconBlock({ tone, children }: { tone: IconTone; children: ReactNode }) {
  return (
    <span
      aria-hidden
      className={cn(
        'flex size-8 shrink-0 items-center justify-center rounded-icon text-white [&_svg]:size-[17px] [&_svg]:[stroke-width:2]',
        ICON_TONES[tone],
      )}
    >
      {children}
    </span>
  )
}

/**
 * 一行设置。
 * - control：右侧的值 / 开关 / 按钮
 * - below：在标题下方整行展开的内容（输入框、分段控件放不下右侧时用）
 * - stackOnMobile：窄屏把 control 挪到标题下方
 */
export function ListRow({
  icon,
  iconTone = 'brand',
  title,
  subtitle,
  control,
  below,
  onClick,
  chevron = false,
  stackOnMobile = false,
  className,
  titleId,
}: {
  icon?: ReactNode
  iconTone?: IconTone
  title: ReactNode
  subtitle?: ReactNode
  control?: ReactNode
  below?: ReactNode
  onClick?: () => void
  chevron?: boolean
  stackOnMobile?: boolean
  className?: string
  titleId?: string
}) {
  const content = (
    <>
      <div
        className={cn(
          'flex min-h-[52px] items-center gap-3 px-4 py-2.5',
          stackOnMobile && 'max-sm:items-start max-sm:py-3',
        )}
      >
        {icon && <IconBlock tone={iconTone}>{icon}</IconBlock>}
        <div
          className={cn(
            'flex min-w-0 flex-1 items-center gap-3',
            stackOnMobile && 'max-sm:flex-col max-sm:items-stretch max-sm:gap-2.5',
            stackOnMobile && icon && 'max-sm:pt-1.5',
          )}
        >
          <div className="min-w-0 flex-1">
            <p id={titleId} className="text-[14px] font-medium leading-5 text-text">
              {title}
            </p>
            {subtitle && <div className="mt-0.5 text-caption text-text-3">{subtitle}</div>}
          </div>
          {control && (
            <div className={cn('flex shrink-0 items-center gap-2', stackOnMobile && 'max-sm:w-full')}>
              {control}
            </div>
          )}
        </div>
        {chevron && <ChevronRight className="size-4 shrink-0 text-text-4" />}
      </div>
      {below && <div className={cn('px-4 pb-4', icon && 'sm:pl-[60px]')}>{below}</div>}
    </>
  )

  const divider = cn(
    'relative not-first:before:absolute not-first:before:right-0 not-first:before:top-0 not-first:before:h-px not-first:before:bg-border',
    icon ? 'not-first:before:left-[60px]' : 'not-first:before:left-4',
  )

  if (onClick) {
    return (
      <button
        type="button"
        onClick={onClick}
        className={cn(
          divider,
          'block w-full text-left transition-colors duration-(--duration-fast) hover:bg-hover focus-visible:-outline-offset-2',
          className,
        )}
      >
        {content}
      </button>
    )
  }
  return <div className={cn(divider, className)}>{content}</div>
}
