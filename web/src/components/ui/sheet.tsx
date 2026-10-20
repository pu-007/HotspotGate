import { useRef, type PointerEvent, type ReactNode } from 'react'
import * as RadixDialog from '@radix-ui/react-dialog'
import { X } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { useIsCompact } from '@/hooks/useMediaQuery'
import { cn } from '@/lib/utils'

/**
 * 抽屉：桌面从右侧滑入（宽 440），手机从底部弹出（圆角顶 + 把手，可下拉关闭）。
 * 设备详情和编辑都在这里，不跳新页面。
 */
export function Sheet({
  open,
  onOpenChange,
  title,
  description,
  children,
  footer,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  /** 给读屏用的标题；可视标题由内容自己画 */
  title: string
  description?: string
  children: ReactNode
  footer?: ReactNode
}) {
  const compact = useIsCompact()
  const side = compact ? 'bottom' : 'right'
  const contentRef = useRef<HTMLDivElement>(null)
  const drag = useRef<{ startY: number; startAt: number; offset: number } | null>(null)

  // —— 底部抽屉下拉关闭：只在把手区域生效，不和内容滚动抢手势 ——
  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    if (side !== 'bottom') return
    drag.current = { startY: event.clientY, startAt: performance.now(), offset: 0 }
    event.currentTarget.setPointerCapture(event.pointerId)
  }
  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const state = drag.current
    const node = contentRef.current
    if (!state || !node) return
    state.offset = Math.max(0, event.clientY - state.startY)
    node.style.transition = 'none'
    node.style.translate = `0 ${state.offset}px`
  }
  const onPointerUp = () => {
    const state = drag.current
    const node = contentRef.current
    drag.current = null
    if (!state || !node) return
    const velocity = state.offset / Math.max(1, performance.now() - state.startAt)
    node.style.transition = 'translate 220ms cubic-bezier(0.16, 1, 0.3, 1)'
    if (state.offset > 120 || velocity > 0.6) {
      // 退场动画会从当前拖到的位置接着往下走；关掉后节点会被卸载，内联样式不用清
      onOpenChange(false)
    } else {
      node.style.translate = '0 0'
    }
  }

  return (
    <RadixDialog.Root open={open} onOpenChange={onOpenChange}>
      <RadixDialog.Portal>
        <RadixDialog.Overlay className="hg-scrim fixed inset-0 z-50 bg-scrim" />
        <RadixDialog.Content
          ref={contentRef}
          data-side={side}
          className={cn(
            'hg-sheet fixed z-50 flex flex-col bg-surface shadow-overlay focus:outline-none',
            side === 'right'
              ? 'inset-y-0 right-0 w-full max-w-[440px] border-l'
              : 'inset-x-0 bottom-0 max-h-[92dvh] rounded-t-[24px] border-t',
          )}
        >
          <RadixDialog.Title className="sr-only">{title}</RadixDialog.Title>
          <RadixDialog.Description className="sr-only">{description ?? title}</RadixDialog.Description>

          {side === 'bottom' && (
            <div
              className="flex shrink-0 touch-none justify-center pb-1 pt-2.5"
              onPointerDown={onPointerDown}
              onPointerMove={onPointerMove}
              onPointerUp={onPointerUp}
              onPointerCancel={onPointerUp}
              aria-hidden
            >
              <span className="h-1 w-9 rounded-full bg-border-strong" />
            </div>
          )}

          <RadixDialog.Close asChild>
            <Button
              variant="ghost"
              size="icon-sm"
              className={cn(
                'absolute right-3 z-10 bg-surface/85 backdrop-blur-sm hover:bg-sunken',
                side === 'right' ? 'top-3' : 'top-4',
              )}
              aria-label="关闭"
            >
              <X />
            </Button>
          </RadixDialog.Close>

          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain">{children}</div>

          {footer && (
            <div className="shrink-0 border-t px-6 py-4 pb-[max(16px,env(safe-area-inset-bottom))]">
              {footer}
            </div>
          )}
        </RadixDialog.Content>
      </RadixDialog.Portal>
    </RadixDialog.Root>
  )
}
