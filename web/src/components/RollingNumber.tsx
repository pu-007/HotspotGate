import { useEffect, useRef, useState } from 'react'

import { splitUnit } from '@/lib/format'
import { cn } from '@/lib/utils'

type Direction = 'up' | 'down'

/**
 * 逐位滚动的数字（里程表效果）。网速、今日流量这类会变的读数都用它。
 *
 * 每一位是一个独立的格子，只有变了的那一位动：新字符从下方滑入、旧字符向上滑出，
 * 数值变小时方向反过来；400ms、cubic-bezier(0.16, 1, 0.3, 1)，配合透明度。
 * 数字用 tabular-nums，位宽不变，滚动时整行不会左右晃。
 * 格子按「从右往左第几位」对齐：2.4 → 12.4 时个位、小数位原地滚，只在最左边多出一格。
 * 单位（KB/s → MB/s）变化时单独淡入。
 *
 * 读屏只读完整文本，不读一个个格子。
 */
export function RollingNumber({
  value,
  format,
  className,
  unitClassName,
}: {
  value: number
  /** 把数值格式化成文本，例如 formatRate → `2.4 MB/s` */
  format: (value: number) => string
  className?: string
  /** 传了就把单位拆出来单独排版（小一号、淡一档）；不传整串一起滚 */
  unitClassName?: string
}) {
  const text = format(value)
  const split = unitClassName !== undefined
  const [number, unit] = split ? splitUnit(text) : [text, '']

  // 方向按数值大小定：变大往上滚，变小往下滚
  const previous = useRef(value)
  const direction: Direction = value >= previous.current ? 'up' : 'down'
  useEffect(() => {
    previous.current = value
  }, [value])

  const chars = [...number]
  return (
    <span className={cn('inline-flex items-baseline tabular-nums', className)}>
      <span className="sr-only">{text}</span>
      <span aria-hidden className="inline-flex">
        {chars.map((char, index) => (
          <RollingChar key={chars.length - 1 - index} char={char} direction={direction} />
        ))}
      </span>
      {split && unit && (
        <span key={unit} aria-hidden className={cn('hg-unit-in', unitClassName)}>
          {unit}
        </span>
      )}
    </span>
  )
}

function RollingChar({ char, direction }: { char: string; direction: Direction }) {
  const [slot, setSlot] = useState({ current: char, previous: null as string | null, dir: direction, id: 0 })

  // 字符变了：把旧字符留下来播退场，新字符播进场（渲染期间根据 props 调整 state，React 推荐的写法）
  if (char !== slot.current) {
    setSlot({ current: char, previous: slot.current, dir: direction, id: slot.id + 1 })
  }

  return (
    <span className="hg-roll-slot">
      {slot.previous !== null && (
        <span
          key={`out-${slot.id}`}
          className={slot.dir === 'up' ? 'hg-roll-out-up' : 'hg-roll-out-down'}
          onAnimationEnd={() => setSlot((s) => (s.id === slot.id ? { ...s, previous: null } : s))}
        >
          {slot.previous}
        </span>
      )}
      <span key={`in-${slot.id}`} className={slot.id > 0 ? (slot.dir === 'up' ? 'hg-roll-in-up' : 'hg-roll-in-down') : undefined}>
        {slot.current}
      </span>
    </span>
  )
}
