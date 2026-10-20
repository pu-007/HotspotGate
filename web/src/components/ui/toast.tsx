import { createContext, useCallback, useContext, useRef, useState, type ReactNode } from 'react'
import { CircleAlert, CircleCheck } from 'lucide-react'

import { cn } from '@/lib/utils'

/**
 * 轻提示：底部浮起的胶囊，text 底反色字（深色主题自然反过来），2.6s 自动消失。
 * 自己写一个，不为这点功能再引一个库。
 */
type Tone = 'default' | 'success' | 'error'

interface ToastItem {
  id: number
  message: string
  tone: Tone
  state: 'open' | 'closed'
}

type ToastFn = (message: string, options?: { tone?: Tone; durationMs?: number }) => void

const ToastContext = createContext<ToastFn>(() => {})

export const useToast = () => useContext(ToastContext)

const MAX_VISIBLE = 3

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([])
  const nextId = useRef(1)

  const dismiss = useCallback((id: number) => {
    setItems((list) => list.map((item) => (item.id === id ? { ...item, state: 'closed' } : item)))
    window.setTimeout(() => setItems((list) => list.filter((item) => item.id !== id)), 200)
  }, [])

  const toast = useCallback<ToastFn>(
    (message, options = {}) => {
      const id = nextId.current++
      const item: ToastItem = { id, message, tone: options.tone ?? 'default', state: 'open' }
      // 同一句话连着弹（比如连点复制）只保留一条
      setItems((list) => [...list.filter((other) => other.message !== message), item].slice(-MAX_VISIBLE))
      window.setTimeout(() => dismiss(id), options.durationMs ?? 2600)
    },
    [dismiss],
  )

  return (
    <ToastContext.Provider value={toast}>
      {children}
      <div
        role="status"
        aria-live="polite"
        className={cn(
          'pointer-events-none fixed inset-x-0 z-[80] flex flex-col items-center gap-2 px-4',
          'bottom-[calc(76px+env(safe-area-inset-bottom))] lg:bottom-8 lg:pl-[248px]',
        )}
      >
        {items.map((item) => (
          <div
            key={item.id}
            data-state={item.state}
            className={cn(
              'hg-toast pointer-events-auto flex max-w-[min(92vw,440px)] items-center gap-2 rounded-full',
              'bg-text py-2.5 pl-4 pr-5 text-[13px] font-medium text-surface shadow-overlay',
            )}
            onClick={() => dismiss(item.id)}
          >
            {item.tone === 'success' && <CircleCheck className="size-4 shrink-0 text-live" />}
            {item.tone === 'error' && <CircleAlert className="size-4 shrink-0 text-[#ff8a80]" />}
            <span className="min-w-0">{item.message}</span>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}
