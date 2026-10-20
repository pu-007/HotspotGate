import type { ReactNode } from 'react'

import { clamp, cn } from '@/lib/utils'

export type MeterTone = 'accent' | 'warning' | 'danger'

/** 用量配色：≥80% 警告，超限转红。 */
export function usageTone(ratio: number, breached: boolean): MeterTone {
  if (breached || ratio >= 1) return 'danger'
  if (ratio >= 0.8) return 'warning'
  return 'accent'
}

const STROKES: Record<MeterTone, string> = {
  accent: 'var(--color-accent)',
  warning: 'var(--color-warning)',
  danger: 'var(--color-danger)',
}

/** SIM 用量环：线宽 10，轨道 sunken，进度按用量着色，从 12 点方向顺时针走。 */
export function RingProgress({
  ratio,
  tone = 'accent',
  size = 128,
  stroke = 10,
  children,
  label,
}: {
  ratio: number | null
  tone?: MeterTone
  size?: number
  stroke?: number
  children?: ReactNode
  label: string
}) {
  const radius = (size - stroke) / 2
  const circumference = 2 * Math.PI * radius
  const progress = ratio === null ? 0 : clamp(ratio, 0, 1)
  // 用了一点点也要看得见，别让 0.3% 显示成空环
  const visible = progress > 0 ? Math.max(progress, 0.015) : 0

  return (
    <div
      className="relative shrink-0"
      style={{ width: size, height: size }}
      role="img"
      aria-label={label}
    >
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-90">
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="var(--color-sunken)"
          strokeWidth={stroke}
        />
        {visible > 0 && (
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            fill="none"
            stroke={STROKES[tone]}
            strokeWidth={stroke}
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={circumference * (1 - visible)}
            className="hg-motion-safe-transition transition-[stroke-dashoffset,stroke] duration-700 ease-emphasized"
          />
        )}
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center">
        {children}
      </div>
    </div>
  )
}

/** 4px 细进度条（StatTile 底部用）。 */
export function LinearProgress({
  ratio,
  tone = 'accent',
  className,
}: {
  ratio: number
  tone?: MeterTone
  className?: string
}) {
  const progress = clamp(ratio, 0, 1)
  return (
    <div className={cn('h-1 w-full overflow-hidden rounded-full bg-sunken', className)}>
      <div
        className={cn(
          'hg-motion-safe-transition h-full rounded-full transition-[width] duration-700 ease-emphasized',
          tone === 'accent' && 'bg-accent',
          tone === 'warning' && 'bg-warning',
          tone === 'danger' && 'bg-danger',
        )}
        style={{ width: `${progress > 0 ? Math.max(progress * 100, 2) : 0}%` }}
      />
    </div>
  )
}

/** 信号格：4 格，高度递增，已亮 text，未亮 border。 */
export function SignalBars({ level, className }: { level: number; className?: string }) {
  return (
    <span
      role="img"
      aria-label={`信号 ${level} 格`}
      className={cn('inline-flex h-[14px] items-end gap-[2px]', className)}
    >
      {[1, 2, 3, 4].map((bar) => (
        <span
          key={bar}
          className={cn(
            'w-[3px] rounded-[1px] transition-colors',
            bar <= level ? 'bg-text' : 'bg-border-strong',
          )}
          style={{ height: 3 + bar * 2.75 }}
        />
      ))}
    </span>
  )
}
