import { cn } from '@/lib/utils'

/**
 * 品牌标：深青圆角方块 + 三道 Wi-Fi 弧线，底下那个点用 glow 色——热点「亮着」。
 */
export function LogoMark({ className }: { className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        'relative flex size-8 shrink-0 items-center justify-center overflow-hidden rounded-[10px] bg-brand',
        'shadow-[0_6px_14px_-6px_rgb(11_61_74/0.6),inset_0_1px_0_rgb(255_255_255/0.08)]',
        className,
      )}
    >
      <span className="absolute inset-0 bg-[radial-gradient(circle_at_100%_0%,rgb(94_234_212/0.35),transparent_65%)]" />
      <svg viewBox="0 0 24 24" fill="none" className="relative size-[62%]">
        <path
          d="M3.5 9.2a12.5 12.5 0 0 1 17 0"
          stroke="white"
          strokeOpacity="0.55"
          strokeWidth="2.2"
          strokeLinecap="round"
        />
        <path
          d="M6.6 12.6a8 8 0 0 1 10.8 0"
          stroke="white"
          strokeOpacity="0.8"
          strokeWidth="2.2"
          strokeLinecap="round"
        />
        <path d="M9.6 15.9a3.6 3.6 0 0 1 4.8 0" stroke="white" strokeWidth="2.2" strokeLinecap="round" />
        <circle cx="12" cy="19.2" r="1.7" fill="#5EEAD4" />
      </svg>
    </span>
  )
}

export function Wordmark({ className, subtitle = true }: { className?: string; subtitle?: boolean }) {
  return (
    <span className={cn('flex min-w-0 items-center gap-2.5', className)}>
      <LogoMark />
      <span className="min-w-0 leading-none">
        <span className="block text-[15px] font-semibold tracking-[-0.01em] text-text">HotspotGate</span>
        {subtitle && <span className="mt-1 block text-[11px] text-text-3">热点网关后台</span>}
      </span>
    </span>
  )
}
