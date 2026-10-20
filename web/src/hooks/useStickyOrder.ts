import { useRef } from 'react'

/**
 * 「粘滞」排序：大体按分数从高到低，但不让列表每两秒跳一次。
 *
 * 直接按实时速率排，两台都在跑几 MB/s 的设备会因为一点抖动来回换位，想点的那行刚好跑了。
 * 这里保留上一次的顺序，只有当下面那台比上面那台快出 threshold 倍（再加一点绝对余量）时才往上挪。
 * 新出现的按分数插进去；第一次渲染就是普通的降序。
 */
export function useStickyOrder<T>(
  items: T[],
  keyOf: (item: T) => string,
  scoreOf: (item: T) => number,
  { threshold = 1.5, margin = 2048 }: { threshold?: number; margin?: number } = {},
): T[] {
  const orderRef = useRef<string[]>([])
  const byKey = new Map(items.map((item) => [keyOf(item), item]))
  const score = (key: string) => scoreOf(byKey.get(key) as T)

  const kept = orderRef.current.filter((key) => byKey.has(key))
  const keptSet = new Set(kept)
  const fresh = items
    .map(keyOf)
    .filter((key) => !keptSet.has(key))
    .sort((a, b) => score(b) - score(a))
  const order = [...kept, ...fresh]

  // 带滞回的插入排序：只有明显更快才越过上一位
  for (let i = 1; i < order.length; i += 1) {
    let j = i
    while (j > 0 && score(order[j]) > score(order[j - 1]) * threshold + margin) {
      ;[order[j - 1], order[j]] = [order[j], order[j - 1]]
      j -= 1
    }
  }

  orderRef.current = order
  return order.map((key) => byKey.get(key) as T)
}
