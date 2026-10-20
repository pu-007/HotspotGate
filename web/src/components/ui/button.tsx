import type { ComponentProps, ReactNode } from 'react'
import { LoaderCircle } from 'lucide-react'

import { cn } from '@/lib/utils'

/**
 * 按钮。规范第 6 节：primary / secondary / tonal / ghost / danger，高度 40 · 36 · 30。
 * 另有两种只在品牌深青底上用的：inverse（白底深青字，品牌底上的主按钮）与 glass（半透明）。
 */
export type ButtonVariant =
  | 'primary'
  | 'secondary'
  | 'tonal'
  | 'ghost'
  | 'danger'
  | 'danger-soft'
  | 'inverse'
  | 'glass'

export type ButtonSize = 'lg' | 'md' | 'sm' | 'icon-lg' | 'icon' | 'icon-sm'

const VARIANTS: Record<ButtonVariant, string> = {
  primary:
    'bg-brand text-on-brand hover:bg-brand-hover shadow-[0_1px_2px_rgb(11_61_74/0.18),inset_0_1px_0_rgb(255_255_255/0.06)]',
  secondary: 'border border-border-strong bg-surface text-text hover:bg-hover',
  tonal:
    'bg-accent-soft text-accent-text hover:bg-[color-mix(in_oklab,var(--color-accent-soft),var(--color-accent)_10%)]',
  ghost: 'text-text-2 hover:bg-sunken hover:text-text',
  danger:
    'bg-danger text-white hover:bg-[color-mix(in_oklab,var(--color-danger),black_8%)] shadow-[0_1px_2px_rgb(217_48_37/0.2)]',
  'danger-soft':
    'bg-danger-soft text-danger-text hover:bg-[color-mix(in_oklab,var(--color-danger-soft),var(--color-danger)_10%)]',
  inverse:
    'bg-on-brand text-brand hover:bg-[color-mix(in_oklab,var(--color-on-brand),var(--color-glow)_14%)] shadow-[0_8px_20px_-8px_rgb(0_0_0/0.35)]',
  glass: 'text-on-brand hover:bg-white/12 focus-visible:outline-glow',
}

const SIZES: Record<ButtonSize, string> = {
  lg: 'h-10 gap-2 px-4 text-[14px] [&_svg]:size-[18px]',
  md: 'h-9 gap-2 px-3.5 text-[14px] [&_svg]:size-4',
  sm: 'h-[30px] gap-1.5 rounded-[8px] px-3 text-[13px] [&_svg]:size-[15px]',
  'icon-lg': 'size-10 [&_svg]:size-5',
  icon: 'size-9 [&_svg]:size-[18px]',
  'icon-sm': 'size-[30px] rounded-[8px] [&_svg]:size-4',
}

export interface ButtonProps extends ComponentProps<'button'> {
  variant?: ButtonVariant
  size?: ButtonSize
  /** 执行中：转圈、禁用，宽度不变 */
  loading?: boolean
  /** 前置图标；loading 时被转圈替换，按钮不会因此变宽 */
  icon?: ReactNode
}

export function Button({
  variant = 'secondary',
  size = 'md',
  loading = false,
  icon,
  className,
  children,
  disabled,
  type = 'button',
  ...props
}: ButtonProps) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      className={cn(
        'hg-press inline-flex shrink-0 select-none items-center justify-center whitespace-nowrap rounded-control font-medium',
        'disabled:pointer-events-none disabled:opacity-50 [&_svg]:shrink-0',
        VARIANTS[variant],
        SIZES[size],
        loading && 'disabled:opacity-80',
        className,
      )}
      {...props}
    >
      {loading ? <LoaderCircle className="animate-spin" aria-hidden /> : icon}
      {children}
    </button>
  )
}
