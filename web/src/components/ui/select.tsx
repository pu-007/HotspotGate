import * as RadixSelect from '@radix-ui/react-select'
import { Check, ChevronDown } from 'lucide-react'

import { cn } from '@/lib/utils'

export interface SelectOption<T extends string> {
  value: T
  label: string
  /** 选项下面的一行说明 */
  hint?: string
}

/** 下拉选择。触发器长得和输入框一样，菜单是浮层卡片。 */
export function Select<T extends string>({
  value,
  onChange,
  options,
  id,
  ariaLabel,
  className,
  disabled,
  size = 'md',
}: {
  value: T
  onChange: (value: T) => void
  options: SelectOption<T>[]
  id?: string
  ariaLabel?: string
  className?: string
  disabled?: boolean
  size?: 'md' | 'sm'
}) {
  const current = options.find((option) => option.value === value)
  return (
    <RadixSelect.Root value={value} onValueChange={(next) => onChange(next as T)} disabled={disabled}>
      <RadixSelect.Trigger
        id={id}
        aria-label={ariaLabel}
        className={cn(
          'group inline-flex w-full min-w-0 items-center justify-between gap-2 rounded-control border border-transparent bg-sunken text-left text-text',
          'transition-[background-color,border-color,box-shadow] duration-(--duration-fast)',
          'hover:border-border-strong focus:outline-none focus-visible:border-accent focus-visible:ring-[3px] focus-visible:ring-accent/15',
          'data-[state=open]:border-accent data-[state=open]:bg-surface',
          'disabled:cursor-not-allowed disabled:opacity-60',
          size === 'md' ? 'h-10 px-3 text-[14px]' : 'h-9 px-3 text-[13px]',
          className,
        )}
      >
        <span className="truncate">
          <RadixSelect.Value>{current?.label}</RadixSelect.Value>
        </span>
        <RadixSelect.Icon asChild>
          <ChevronDown className="size-4 shrink-0 text-text-3 transition-transform duration-(--duration-base) group-data-[state=open]:rotate-180" />
        </RadixSelect.Icon>
      </RadixSelect.Trigger>

      <RadixSelect.Portal>
        <RadixSelect.Content
          position="popper"
          sideOffset={6}
          collisionPadding={12}
          className={cn(
            'hg-popover z-[70] max-h-[min(320px,var(--radix-select-content-available-height))] min-w-[var(--radix-select-trigger-width)]',
            'overflow-hidden rounded-[14px] border bg-surface p-1.5 shadow-overlay',
          )}
        >
          <RadixSelect.Viewport>
            {options.map((option) => (
              <RadixSelect.Item
                key={option.value}
                value={option.value}
                className={cn(
                  'relative flex cursor-pointer select-none items-center gap-2 rounded-[9px] py-2 pl-2.5 pr-9 text-[14px] text-text outline-none',
                  'data-[highlighted]:bg-hover data-[state=checked]:font-medium',
                )}
              >
                <div className="min-w-0">
                  <RadixSelect.ItemText>{option.label}</RadixSelect.ItemText>
                  {option.hint && <p className="text-caption text-text-3">{option.hint}</p>}
                </div>
                <RadixSelect.ItemIndicator className="absolute right-2.5 flex items-center text-accent">
                  <Check className="size-4" />
                </RadixSelect.ItemIndicator>
              </RadixSelect.Item>
            ))}
          </RadixSelect.Viewport>
        </RadixSelect.Content>
      </RadixSelect.Portal>
    </RadixSelect.Root>
  )
}
