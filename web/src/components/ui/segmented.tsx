import { useCallback, useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'

import { cn } from '@/lib/utils'

export interface SegmentOption<T extends string> {
  value: T
  label: ReactNode
  /** 只有图标时给读屏用的名字 */
  ariaLabel?: string
  disabled?: boolean
}

/**
 * 分段控件：sunken 轨道 + 滑动的选中块。
 *
 * 选中块是一个独立的绝对定位层，按选中项的实际位置和宽度移动——
 * 选项宽度不等（「5G 优先」比「仅 4G」宽）时也能严丝合缝。
 * 首次定位不做过渡，免得一进页面就看见它从左边滑过来。
 */
export function SegmentedControl<T extends string>({
  value,
  onChange,
  options,
  size = 'md',
  ariaLabel,
  fullWidth = false,
  stretchOnMobile = false,
  disabled = false,
  className,
}: {
  value: T
  onChange: (value: T) => void
  options: SegmentOption<T>[]
  size?: 'md' | 'sm'
  ariaLabel: string
  fullWidth?: boolean
  /** 窄屏（<640px）撑满一行、选项等分 */
  stretchOnMobile?: boolean
  disabled?: boolean
  className?: string
}) {
  const trackRef = useRef<HTMLDivElement>(null)
  const itemRefs = useRef(new Map<T, HTMLButtonElement>())
  const [thumb, setThumb] = useState<{ left: number; width: number } | null>(null)
  const [animate, setAnimate] = useState(false)

  const measure = useCallback(() => {
    const item = itemRefs.current.get(value)
    if (!item) {
      setThumb(null)
      return
    }
    setThumb({ left: item.offsetLeft, width: item.offsetWidth })
  }, [value])

  useLayoutEffect(() => {
    measure()
  }, [measure, options.length])

  useLayoutEffect(() => {
    const track = trackRef.current
    if (!track) return
    const observer = new ResizeObserver(() => measure())
    observer.observe(track)
    // 等第一次定位画出来之后再打开过渡
    const frame = requestAnimationFrame(() => setAnimate(true))
    return () => {
      observer.disconnect()
      cancelAnimationFrame(frame)
    }
  }, [measure])

  const enabled = options.filter((option) => !option.disabled)

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (!['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End'].includes(event.key)) {
      return
    }
    event.preventDefault()
    const index = enabled.findIndex((option) => option.value === value)
    let next = index
    if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') next = Math.max(0, index - 1)
    if (event.key === 'ArrowRight' || event.key === 'ArrowDown') {
      next = Math.min(enabled.length - 1, index + 1)
    }
    if (event.key === 'Home') next = 0
    if (event.key === 'End') next = enabled.length - 1
    const target = enabled[next]
    if (target && target.value !== value) {
      onChange(target.value)
      itemRefs.current.get(target.value)?.focus()
    }
  }

  return (
    <div
      ref={trackRef}
      role="radiogroup"
      aria-label={ariaLabel}
      aria-disabled={disabled || undefined}
      onKeyDown={onKeyDown}
      className={cn(
        'relative isolate inline-flex shrink-0 rounded-control bg-sunken p-[3px]',
        fullWidth && 'flex w-full',
        stretchOnMobile && 'max-sm:flex max-sm:w-full',
        disabled && 'opacity-60',
        className,
      )}
    >
      {thumb && (
        <span
          aria-hidden
          className={cn(
            'absolute inset-y-[3px] left-0 -z-10 rounded-[8px] bg-thumb shadow-thumb',
            animate &&
              'hg-motion-safe-transition transition-[translate,width] duration-(--duration-base) ease-emphasized',
          )}
          style={{ width: thumb.width, translate: `${thumb.left}px 0` }}
        />
      )}
      {options.map((option) => {
        const selected = option.value === value
        return (
          <button
            key={option.value}
            ref={(node) => {
              if (node) itemRefs.current.set(option.value, node)
              else itemRefs.current.delete(option.value)
            }}
            type="button"
            role="radio"
            aria-checked={selected}
            aria-label={option.ariaLabel}
            tabIndex={selected ? 0 : -1}
            disabled={disabled || option.disabled}
            onClick={() => !selected && onChange(option.value)}
            className={cn(
              'inline-flex min-w-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[8px] font-medium',
              'transition-colors duration-(--duration-fast) focus-visible:outline-offset-0',
              'disabled:cursor-not-allowed [&_svg]:size-[15px] [&_svg]:shrink-0',
              size === 'md' ? 'h-[30px] px-3 text-[13px]' : 'h-6 px-2.5 text-[12px]',
              fullWidth && 'flex-1',
              stretchOnMobile && 'max-sm:flex-1 max-sm:px-1.5',
              selected ? 'text-text' : 'text-text-3 hover:text-text-2',
            )}
          >
            {option.label}
          </button>
        )
      })}
    </div>
  )
}
