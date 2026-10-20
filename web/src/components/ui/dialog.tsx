import {
  createContext,
  useCallback,
  useContext,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import * as RadixDialog from '@radix-ui/react-dialog'
import { CircleAlert } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { useOverlayLock } from '@/app/overlay'
import { cn } from '@/lib/utils'

/**
 * 弹窗。规范：Dialog 只用于确认——标题 + 一句话后果 + 两个按钮。
 * 流量上限、校准用量这两个小表单也借它的壳（内容少，抽屉太重）。
 */
export function Dialog({
  open,
  onOpenChange,
  title,
  description,
  children,
  footer,
  dismissible = true,
  size = 'sm',
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: ReactNode
  description?: ReactNode
  children?: ReactNode
  footer?: ReactNode
  /** false 时点遮罩、按 Esc 都关不掉（执行中） */
  dismissible?: boolean
  size?: 'sm' | 'md'
}) {
  useOverlayLock(open)

  return (
    <RadixDialog.Root
      open={open}
      onOpenChange={(next) => {
        if (!next && !dismissible) return
        onOpenChange(next)
      }}
    >
      <RadixDialog.Portal>
        <RadixDialog.Overlay className="hg-scrim fixed inset-0 z-50 bg-scrim" />
        <RadixDialog.Content
          className={cn(
            'hg-dialog fixed left-1/2 top-1/2 z-50 w-[calc(100%-32px)] -translate-x-1/2 -translate-y-1/2',
            'max-h-[calc(100dvh-48px)] overflow-y-auto rounded-[20px] border bg-surface p-6 shadow-overlay',
            'focus:outline-none',
            size === 'sm' ? 'max-w-[400px]' : 'max-w-[460px]',
          )}
        >
          <RadixDialog.Title className="text-h2 text-text">{title}</RadixDialog.Title>
          {description ? (
            <RadixDialog.Description className="mt-2 text-callout text-text-2">
              {description}
            </RadixDialog.Description>
          ) : (
            <RadixDialog.Description className="sr-only">{title}</RadixDialog.Description>
          )}
          {children && <div className="mt-5">{children}</div>}
          {footer && (
            <div className="mt-6 grid grid-cols-2 gap-3 sm:flex sm:justify-end [&>button]:w-full sm:[&>button]:w-auto">
              {footer}
            </div>
          )}
        </RadixDialog.Content>
      </RadixDialog.Portal>
    </RadixDialog.Root>
  )
}

export interface ConfirmOptions {
  title: string
  /** 一句话讲清后果 */
  description?: ReactNode
  /** 动作按钮，动词开头：「关闭热点」「设为数据卡」 */
  confirmLabel: string
  tone?: 'primary' | 'danger'
  /** 确认后执行。执行中按钮转圈；抛错就把原因显示在弹窗里，用户可以重试或取消。 */
  action: () => Promise<void> | void
}

type ConfirmFn = (options: ConfirmOptions) => Promise<boolean>

const ConfirmContext = createContext<ConfirmFn>(() => Promise.resolve(false))

export const useConfirm = () => useContext(ConfirmContext)

/**
 * 全局确认框。
 *
 * `await confirm({ ..., action })` 一步到位：弹窗、执行、转圈、出错留在弹窗里，成功才关。
 * 调用方不必各自维护 open / busy / error 三个状态。
 */
export function ConfirmProvider({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false)
  // 关的时候还要播退场动画，内容得留着，所以和 open 分开存
  const [shown, setShown] = useState<ConfirmOptions | null>(null)
  const [running, setRunning] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const resolver = useRef<((value: boolean) => void) | null>(null)

  const confirm = useCallback<ConfirmFn>((options) => {
    resolver.current?.(false)
    return new Promise<boolean>((resolve) => {
      resolver.current = resolve
      setShown(options)
      setError(null)
      setRunning(false)
      setOpen(true)
    })
  }, [])

  const finish = (result: boolean) => {
    resolver.current?.(result)
    resolver.current = null
    setOpen(false)
  }

  const run = async () => {
    if (!shown) return
    setRunning(true)
    setError(null)
    try {
      await shown.action()
      finish(true)
    } catch (e) {
      setError(e instanceof Error ? e.message : '操作没成功，再试一次')
    } finally {
      setRunning(false)
    }
  }

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      <Dialog
        open={open}
        onOpenChange={(next) => !next && finish(false)}
        dismissible={!running}
        title={shown?.title ?? ''}
        description={shown?.description}
        footer={
          <>
            <Button variant="secondary" onClick={() => finish(false)} disabled={running}>
              取消
            </Button>
            <Button
              variant={shown?.tone === 'danger' ? 'danger' : 'primary'}
              onClick={run}
              loading={running}
            >
              {shown?.confirmLabel}
            </Button>
          </>
        }
      >
        {error && (
          <p
            role="alert"
            className="flex items-start gap-2 rounded-block bg-danger-soft px-3 py-2.5 text-callout text-danger-text"
          >
            <CircleAlert className="mt-0.5 size-4 shrink-0" />
            {error}
          </p>
        )}
      </Dialog>
    </ConfirmContext.Provider>
  )
}
