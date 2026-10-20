import { RANGE_MS, type TimeRange, type TrafficSeries } from '@/lib/api'
import { formatBytesCompact, formatDate, formatTime } from '@/lib/format'

/**
 * 图表数据整理：把后端的细粒度桶重新聚合成适合展示的粗桶，并算好坐标轴刻度。
 *
 * 后端 24 小时给的是 1 分钟桶（1440 个点），直接画在 600px 宽的卡片里就是一团毛刺；
 * 这里按范围挑一个展示桶宽，让每张图稳定在 30–100 个点，曲线才看得出趋势。
 */

export interface ChartPoint {
  /** 桶起点 */
  t: number
  /** 桶终点 */
  end: number
  rx: number
  tx: number
  total: number
}

const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

export const DISPLAY_BUCKET_MS: Record<TimeRange, number> = {
  '1h': MINUTE,
  '6h': 5 * MINUTE,
  '24h': 15 * MINUTE,
  '7d': 2 * HOUR,
  '30d': DAY,
}

/** 按本地时区对齐到桶边界：小时桶落在整点、天桶落在本地零点。 */
function alignLocal(t: number, bucketMs: number): number {
  const offset = new Date(t).getTimezoneOffset() * MINUTE
  return Math.floor((t - offset) / bucketMs) * bucketMs + offset
}

export function rebucket(
  series: TrafficSeries | null | undefined,
  range: TimeRange,
  now: number,
): ChartPoint[] {
  return rebucketWith(series, RANGE_MS[range], DISPLAY_BUCKET_MS[range], now)
}

/** 指定桶宽重新聚合。空桶补零，横轴才是连续的时间。 */
export function rebucketWith(
  series: TrafficSeries | null | undefined,
  rangeMs: number,
  displayBucketMs: number,
  now: number,
): ChartPoint[] {
  const bucketMs = Math.max(displayBucketMs, series?.bucketMs ?? 0)
  const end = alignLocal(now, bucketMs)
  const start = alignLocal(now - rangeMs, bucketMs) + bucketMs

  const buckets = new Map<number, ChartPoint>()
  for (let t = start; t <= end; t += bucketMs) {
    buckets.set(t, { t, end: t + bucketMs, rx: 0, tx: 0, total: 0 })
  }

  for (const point of series?.points ?? []) {
    const key = alignLocal(point.t, bucketMs)
    const bucket = buckets.get(key)
    if (!bucket) continue
    bucket.rx += point.rx
    bucket.tx += point.tx
    bucket.total += point.rx + point.tx
  }
  return [...buckets.values()]
}

/** 横轴刻度：按范围挑整点 / 整天，窄屏少给几个。 */
export function timeTicks(points: ChartPoint[], range: TimeRange, compact: boolean): number[] {
  if (points.length === 0) return []
  const first = points[0].t
  const last = points[points.length - 1].t

  const steps: Record<TimeRange, [number, number]> = {
    '1h': [15 * MINUTE, 20 * MINUTE],
    '6h': [HOUR, 2 * HOUR],
    '24h': [4 * HOUR, 6 * HOUR],
    '7d': [DAY, 2 * DAY],
    '30d': [5 * DAY, 10 * DAY],
  }
  const step = steps[range][compact ? 1 : 0]

  const ticks: number[] = []
  // 两头的刻度都往里收一点：标签是居中画的，贴着 Y 轴或右边缘的会被裁掉半截（「12:00」变成「12:0」）
  let t = alignLocal(first, step) + step
  while (t <= last - step * 0.2) {
    ticks.push(t)
    t += step
  }
  return ticks
}

export function formatTick(t: number, range: TimeRange): string {
  if (range === '7d' || range === '30d') {
    const date = new Date(t)
    return `${date.getMonth() + 1}/${date.getDate()}`
  }
  return formatTime(t)
}

const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

/** Tooltip 里的时间：一个桶就是一段时间，写成「14:00–14:15」比只写起点更不容易误读。 */
export function formatBucketLabel(point: ChartPoint): string {
  const span = point.end - point.t
  if (span >= DAY) {
    const date = new Date(point.t)
    return `${formatDate(point.t)} ${WEEKDAYS[date.getDay()]}`
  }
  if (span <= MINUTE) return formatTime(point.t)
  const sameDay = new Date(point.t).toDateString() === new Date().toDateString()
  const prefix = span >= HOUR || !sameDay ? `${formatDate(point.t)} ` : ''
  return `${prefix}${formatTime(point.t)}–${formatTime(point.end)}`
}

/**
 * 纵轴刻度：按 1024 进制挑「好读」的步长（256M、512M、1G…），
 * 用十进制挑会出现 954M 这种怪数——1e9 字节换成 MiB 就是它。
 */
export function byteTicks(max: number, count = 3): { domain: [number, number]; ticks: number[] } {
  const safeMax = max > 0 ? max : 1024 * 1024
  let unit = 1
  while (safeMax / unit >= 1024 && unit < 1024 ** 4) unit *= 1024

  const raw = safeMax / unit / count
  const candidates = [0.1, 0.2, 0.25, 0.5, 1, 2, 2.5, 5, 10, 20, 25, 50, 100, 200, 250, 500, 1000]
  const step = (candidates.find((c) => c >= raw) ?? 1000) * unit
  const top = Math.max(step, Math.ceil(safeMax / step) * step)

  const ticks: number[] = []
  for (let v = 0; v <= top + step / 2; v += step) ticks.push(v)
  return { domain: [0, top], ticks }
}

export const formatAxisBytes = (value: number) => (value === 0 ? '0' : formatBytesCompact(value))
