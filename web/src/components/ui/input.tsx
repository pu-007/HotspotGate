import { useId, useState, type ComponentProps, type ReactNode } from 'react'
import { Eye, EyeOff } from 'lucide-react'

import { cn } from '@/lib/utils'

const FIELD_BASE = cn(
  'w-full min-w-0 rounded-control border border-transparent bg-sunken text-text',
  'transition-[background-color,border-color,box-shadow] duration-(--duration-fast) ease-standard',
  'hover:border-border-strong',
  'focus:border-accent focus:bg-surface focus:outline-none focus:ring-[3px] focus:ring-accent/15',
  'disabled:cursor-not-allowed disabled:opacity-60',
  'aria-[invalid=true]:border-danger aria-[invalid=true]:focus:ring-danger/15',
)

export interface InputProps extends Omit<ComponentProps<'input'>, 'size'> {
  size?: 'md' | 'sm'
  invalid?: boolean
  /** 输入框内左侧的图标（例如搜索框的放大镜） */
  leading?: ReactNode
  /** 输入框内右侧的内容（单位、按钮） */
  trailing?: ReactNode
  wrapperClassName?: string
}

/**
 * 输入框：sunken 底，悬停出描边，聚焦转白底 + accent 描边和柔光圈。
 * 规范把 sunken 定为「输入框底」，静止态不画描边，表单看起来更轻。
 */
export function Input({
  size = 'md',
  invalid,
  leading,
  trailing,
  className,
  wrapperClassName,
  ...props
}: InputProps) {
  const field = (
    <input
      aria-invalid={invalid || undefined}
      className={cn(
        FIELD_BASE,
        size === 'md' ? 'h-10 px-3 text-[14px]' : 'h-9 px-3 text-[13px]',
        leading && 'pl-9',
        trailing && 'pr-10',
        className,
      )}
      {...props}
    />
  )
  if (!leading && !trailing) return field
  return (
    <div className={cn('relative w-full', wrapperClassName)}>
      {leading && (
        <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-text-3 [&_svg]:size-4">
          {leading}
        </span>
      )}
      {field}
      {trailing && (
        <span className="absolute inset-y-0 right-1 flex items-center text-text-3">{trailing}</span>
      )}
    </div>
  )
}

/** 密码框：右侧眼睛切换明文。 */
export function PasswordInput(props: Omit<InputProps, 'type' | 'trailing'>) {
  const [visible, setVisible] = useState(false)
  return (
    <Input
      {...props}
      type={visible ? 'text' : 'password'}
      autoCapitalize="off"
      autoCorrect="off"
      spellCheck={false}
      trailing={
        <button
          type="button"
          onClick={() => setVisible(!visible)}
          className="flex size-8 items-center justify-center rounded-[8px] text-text-3 transition-colors hover:bg-hover hover:text-text-2"
          aria-label={visible ? '隐藏密码' : '显示密码'}
          aria-pressed={visible}
        >
          {visible ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
        </button>
      }
    />
  )
}

/** 带标签、提示和错误的表单项。错误优先于提示显示。 */
export function Field({
  label,
  hint,
  error,
  children,
  className,
  htmlFor,
}: {
  label: ReactNode
  hint?: ReactNode
  error?: ReactNode
  children: (ids: { id: string; describedBy?: string }) => ReactNode
  className?: string
  htmlFor?: string
}) {
  const autoId = useId()
  const id = htmlFor ?? autoId
  const messageId = `${id}-message`
  const message = error ?? hint
  return (
    <div className={cn('space-y-1.5', className)}>
      <label htmlFor={id} className="block text-[13px] font-medium text-text-2">
        {label}
      </label>
      {children({ id, describedBy: message ? messageId : undefined })}
      {message && (
        <p
          id={messageId}
          className={cn('text-caption', error ? 'text-danger-text' : 'text-text-3')}
          role={error ? 'alert' : undefined}
        >
          {message}
        </p>
      )}
    </div>
  )
}
