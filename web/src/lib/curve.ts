/**
 * 单调三次插值（Steffen / d3 curveMonotoneX 同款）。
 *
 * 普通的 Catmull-Rom 会在数据陡升陡降处「过冲」，网速曲线就会画到 0 以下；
 * 单调插值保证相邻两点之间不超出它们的范围，曲线圆滑又不撒谎。
 */

export type Point = readonly [number, number]

const sign = (value: number) => (value < 0 ? -1 : 1)

/** 每个点的切线斜率。 */
export function monotoneTangents(points: readonly Point[]): number[] {
  const n = points.length
  const tangents = new Array<number>(n).fill(0)
  if (n < 2) return tangents
  if (n === 2) {
    const slope = (points[1][1] - points[0][1]) / (points[1][0] - points[0][0] || 1)
    tangents[0] = slope
    tangents[1] = slope
    return tangents
  }

  for (let i = 1; i < n - 1; i += 1) {
    const [x0, y0] = points[i - 1]
    const [x1, y1] = points[i]
    const [x2, y2] = points[i + 1]
    const h0 = x1 - x0
    const h1 = x2 - x1
    const s0 = h0 ? (y1 - y0) / h0 : 0
    const s1 = h1 ? (y2 - y1) / h1 : 0
    const p = h0 + h1 ? (s0 * h1 + s1 * h0) / (h0 + h1) : 0
    tangents[i] =
      (sign(s0) + sign(s1)) * Math.min(Math.abs(s0), Math.abs(s1), 0.5 * Math.abs(p)) || 0
  }

  // 两端用单侧差分，和 d3 的 slope2 一致
  const h = points[1][0] - points[0][0]
  tangents[0] = h ? (3 * (points[1][1] - points[0][1])) / h / 2 - tangents[1] / 2 : tangents[1]
  const hn = points[n - 1][0] - points[n - 2][0]
  tangents[n - 1] = hn
    ? (3 * (points[n - 1][1] - points[n - 2][1])) / hn / 2 - tangents[n - 2] / 2
    : tangents[n - 2]
  return tangents
}

/** 生成 SVG path 的 d（只含曲线，不闭合）。 */
export function monotonePath(points: readonly Point[], tangents = monotoneTangents(points)): string {
  const n = points.length
  if (n === 0) return ''
  const fmt = (value: number) => Math.round(value * 100) / 100
  let d = `M${fmt(points[0][0])},${fmt(points[0][1])}`
  if (n === 1) return d
  for (let i = 0; i < n - 1; i += 1) {
    const [x0, y0] = points[i]
    const [x1, y1] = points[i + 1]
    const dx = (x1 - x0) / 3
    d += `C${fmt(x0 + dx)},${fmt(y0 + dx * tangents[i])},${fmt(x1 - dx)},${fmt(y1 - dx * tangents[i + 1])},${fmt(x1)},${fmt(y1)}`
  }
  return d
}

/** 曲线在 x 处的 y（三次 Hermite），给波形末端的小圆点定位。 */
export function sampleAt(points: readonly Point[], tangents: readonly number[], x: number): number {
  const n = points.length
  if (n === 0) return 0
  if (x <= points[0][0]) return points[0][1]
  if (x >= points[n - 1][0]) return points[n - 1][1]
  let i = 0
  while (i < n - 2 && points[i + 1][0] < x) i += 1
  const [x0, y0] = points[i]
  const [x1, y1] = points[i + 1]
  const h = x1 - x0
  if (!h) return y0
  const t = (x - x0) / h
  const t2 = t * t
  const t3 = t2 * t
  return (
    (2 * t3 - 3 * t2 + 1) * y0 +
    (t3 - 2 * t2 + t) * h * tangents[i] +
    (-2 * t3 + 3 * t2) * y1 +
    (t3 - t2) * h * tangents[i + 1]
  )
}
