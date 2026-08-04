import { siAndroid, siApple } from 'simple-icons'
import { HelpCircle, Terminal } from 'lucide-react'

import { cn } from '@/lib/utils'

export type DeviceKind =
  | 'IPHONE'
  | 'IPAD'
  | 'MAC'
  | 'ANDROID'
  | 'WINDOWS'
  | 'LINUX'
  | 'APPLE_OTHER'
  | 'UNKNOWN'

/**
 * Windows 的四窗格标志。
 *
 * simple-icons 已经移除了微软系列图标，所以这里用通用的四方格几何造型自绘，
 * 辨识度够用，也不牵扯品牌素材。
 */
function WindowsGlyph({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden>
      <path d="M0 3.449 9.75 2.1v9.451H0zM10.949 1.949 24 0v11.4H10.949zM0 12.6h9.75v9.451L0 20.699zM10.949 12.6H24V24l-13.051-1.801z" />
    </svg>
  )
}

function BrandGlyph({ path, className }: { path: string; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden>
      <path d={path} />
    </svg>
  )
}

/**
 * 设备图标。
 *
 * 用品牌标志而不是设备轮廓——用户想一眼看出的是「这台是苹果还是安卓」，
 * 至于是 iPhone 还是 iPad，旁边的文字已经写清楚了。
 * 统一用 currentColor，颜色交给外层控制，避免品牌色破坏整体的克制配色。
 */
export function DeviceIcon({ kind, className }: { kind: DeviceKind; className?: string }) {
  const size = cn('size-full', className)

  switch (kind) {
    case 'IPHONE':
    case 'IPAD':
    case 'MAC':
    case 'APPLE_OTHER':
      return <BrandGlyph path={siApple.path} className={size} />
    case 'ANDROID':
      return <BrandGlyph path={siAndroid.path} className={size} />
    case 'WINDOWS':
      return <WindowsGlyph className={size} />
    case 'LINUX':
      return <Terminal className={size} strokeWidth={2} />
    default:
      return <HelpCircle className={size} strokeWidth={2} />
  }
}

/** 带底色方块的设备头像。 */
export function DeviceAvatar({
  kind,
  className,
}: {
  kind: DeviceKind
  className?: string
}) {
  return (
    <div
      className={cn(
        'flex size-9 shrink-0 items-center justify-center rounded-xl border bg-muted/60 text-foreground',
        className,
      )}
    >
      <DeviceIcon kind={kind} className="size-[18px]" />
    </div>
  )
}

export const KIND_LABELS: Record<DeviceKind, string> = {
  IPHONE: 'iPhone',
  IPAD: 'iPad',
  MAC: 'Mac',
  ANDROID: 'Android',
  WINDOWS: 'Windows',
  LINUX: 'Linux',
  APPLE_OTHER: 'Apple 设备',
  UNKNOWN: '未知设备',
}
