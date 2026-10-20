import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

/** 页面标题：h1 + 一行说明，右侧放页面级操作。 */
export function PageHeader({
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
    <header
      className={cn(
        'hg-rise mb-5 flex flex-col gap-3 sm:mb-6 sm:flex-row sm:items-end sm:justify-between',
        className,
      )}
    >
      <div className="min-w-0">
        <h1 className="text-h1 text-text">{title}</h1>
        {description && <p className="mt-1 text-callout text-text-3">{description}</p>}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2 max-sm:w-full">{actions}</div>}
    </header>
  )
}
