import type { ComponentProps, ReactNode } from 'react'
import * as Menu from '@radix-ui/react-dropdown-menu'

import { cn } from '@/lib/utils'

export const DropdownMenu = Menu.Root
export const DropdownMenuTrigger = Menu.Trigger

export function DropdownMenuContent({
  className,
  align = 'end',
  sideOffset = 8,
  ...props
}: ComponentProps<typeof Menu.Content>) {
  return (
    <Menu.Portal>
      <Menu.Content
        align={align}
        sideOffset={sideOffset}
        collisionPadding={12}
        className={cn(
          'hg-popover z-[70] min-w-[188px] rounded-[14px] border bg-surface p-1.5 shadow-overlay focus:outline-none',
          className,
        )}
        {...props}
      />
    </Menu.Portal>
  )
}

export function DropdownMenuItem({
  icon,
  tone = 'default',
  children,
  className,
  ...props
}: ComponentProps<typeof Menu.Item> & { icon?: ReactNode; tone?: 'default' | 'danger' }) {
  return (
    <Menu.Item
      className={cn(
        'flex h-9 cursor-pointer select-none items-center gap-2.5 rounded-[9px] px-2.5 text-[14px] outline-none',
        'transition-colors duration-(--duration-fast) [&_svg]:size-4 [&_svg]:shrink-0',
        'data-[disabled]:pointer-events-none data-[disabled]:opacity-50',
        tone === 'danger'
          ? 'text-danger-text data-[highlighted]:bg-danger-soft [&_svg]:text-danger'
          : 'text-text data-[highlighted]:bg-hover [&_svg]:text-text-3',
        className,
      )}
      {...props}
    >
      {icon}
      {children}
    </Menu.Item>
  )
}

export function DropdownMenuSeparator() {
  return <Menu.Separator className="-mx-1.5 my-1.5 h-px bg-border" />
}
