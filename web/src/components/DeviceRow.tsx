import { ChevronRight } from 'lucide-react'

import { DeviceAvatar } from '@/components/DeviceIcon'
import { formatDuration, formatRate, formatRelative } from '@/lib/format'
import { isIdle, totalRate, type DeviceView } from '@/lib/devices'
import { cn } from '@/lib/utils'

/**
 * 设备行：头像（类型色）+ 名字 + 副标题（IP · 在线时长）+ 右侧实时速率 + chevron。
 * 速率用 accent，空闲时淡成 text3 写「空闲」；离线设备头像半透明、名字降成 text2。
 */
export function DeviceRow({
  device,
  now,
  onClick,
  className,
}: {
  device: DeviceView
  now: number
  onClick: () => void
  className?: string
}) {
  const idle = isIdle(device)
  const subtitle = device.online
    ? [device.connectedMillis > 0 ? `在线 ${formatDuration(device.connectedMillis)}` : '刚连上', device.ip]
    : [`${formatRelative(device.lastSeenAt, now)}在线`, device.ip]

  return (
    <button
      type="button"
      onClick={onClick}
      className={cn(
        'group relative flex w-full items-center gap-3 px-4 py-3 text-left transition-colors duration-(--duration-fast)',
        'hover:bg-hover focus-visible:-outline-offset-2',
        'not-first:before:absolute not-first:before:left-[64px] not-first:before:right-0 not-first:before:top-0 not-first:before:h-px not-first:before:bg-border',
        className,
      )}
    >
      <DeviceAvatar kind={device.kind} offline={!device.online} />
      <div className="min-w-0 flex-1">
        <p className={cn('truncate text-h3', device.online ? 'text-text' : 'text-text-2')}>
          {device.name}
        </p>
        <p className="mt-0.5 truncate text-caption text-text-3">
          {subtitle.filter(Boolean).join(' · ')}
        </p>
      </div>
      <div className="shrink-0 text-right">
        {!device.online ? (
          <span className="text-caption text-text-4">离线</span>
        ) : !device.trafficAvailable ? (
          <span className="text-caption text-text-4">—</span>
        ) : idle ? (
          <span className="text-callout text-text-3">空闲</span>
        ) : (
          <span className="text-callout font-semibold tabular-nums text-accent">
            {formatRate(totalRate(device))}
          </span>
        )}
      </div>
      <ChevronRight className="size-4 shrink-0 text-text-4 transition-transform duration-(--duration-base) group-hover:translate-x-0.5" />
    </button>
  )
}
