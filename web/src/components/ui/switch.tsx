import { cn } from '@/lib/utils'

/**
 * 开关：轨道 40×24，开 = control-on（浅色是 brand），关 = borderStrong，白色滑块带投影。
 * 用原生 button + role=switch，不用再引一个 Radix 包。
 */
export function Switch({
  checked,
  onCheckedChange,
  disabled,
  loading,
  className,
  id,
  ...aria
}: {
  checked: boolean
  onCheckedChange: (checked: boolean) => void
  disabled?: boolean
  /** 提交中：滑块已经挪过去了（乐观更新），只是暂时不让再点 */
  loading?: boolean
  className?: string
  id?: string
  'aria-label'?: string
  'aria-labelledby'?: string
  'aria-describedby'?: string
}) {
  return (
    <button
      id={id}
      type="button"
      role="switch"
      aria-checked={checked}
      aria-busy={loading || undefined}
      disabled={disabled}
      onClick={() => !loading && onCheckedChange(!checked)}
      className={cn(
        'group relative inline-flex h-6 w-10 shrink-0 items-center rounded-full p-0.5',
        'hg-motion-safe-transition transition-colors duration-(--duration-base) ease-standard',
        checked ? 'bg-control-on' : 'bg-border-strong',
        'disabled:cursor-not-allowed disabled:opacity-50',
        loading && 'cursor-progress',
        className,
      )}
      {...aria}
    >
      <span
        aria-hidden
        className={cn(
          'block size-5 rounded-full bg-white shadow-[0_1px_3px_rgb(14_23_38/0.25),0_0_0_0.5px_rgb(14_23_38/0.04)]',
          'hg-motion-safe-transition transition-[translate,scale] duration-(--duration-base) ease-emphasized',
          'group-active:scale-x-110',
          checked ? 'translate-x-4' : 'translate-x-0',
          loading && 'animate-pulse',
        )}
      />
    </button>
  )
}
