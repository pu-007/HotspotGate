import type { RatePoint } from '@/lib/api'
import type { Point } from '@/lib/curve'

/**
 * 实时波形的几何计算（纯函数，方便单独验证）。
 *
 * 横坐标完全由时间决定：x = width − (now − lag − t) × width / WINDOW_MS。
 * lag 取两个推送间隔：新点到达时落在右边缘外两格。单调插值里一个点的切线只看左右邻点，
 * 所以新点到来只会改动画布外那两个点的曲线，画面里的部分一个像素都不变——数据什么时候到都看不出接缝。
 * （lag 只取一个间隔时，新点到达那一刻，正贴在右边缘的点的切线会变，边缘那一小段曲线会轻微「扭」一下。）
 */
export const WINDOW_MS = 120_000
/** 纵轴下限（字节/秒）：闲着时的零碎流量别被放大成惊涛骇浪 */
export const MIN_SCALE = 50_000
const NICE_STEPS = [1, 1.5, 2, 3, 4, 5, 6, 8]

/**
 * 推送间隔：最近几段间距的中位数。
 * 用中位数而不是平均数：偶尔丢一个点、多出一段 4 秒的空档，不该让整条波形跟着平移一下。
 */
export function intervalOf(data: RatePoint[]): number {
  const n = Math.min(6, data.length - 1)
  if (n < 1) return 2000
  const gaps: number[] = []
  for (let i = data.length - n; i < data.length; i += 1) gaps.push(data[i].t - data[i - 1].t)
  gaps.sort((a, b) => a - b)
  const median = gaps[Math.floor(gaps.length / 2)]
  return Math.min(10_000, Math.max(500, median))
}

/** 峰值 ×1.15 后向上取到 1、1.5、2、3、4、5、6、8 ×10ⁿ */
export function niceCeil(value: number): number {
  const target = Math.max(MIN_SCALE, value)
  const exponent = Math.floor(Math.log10(target))
  const base = 10 ** exponent
  for (const step of NICE_STEPS) if (step * base >= target) return step * base
  return 10 * base
}

export interface WaveGeometry {
  rx: Point[]
  tx: Point[]
  /** 画面里可见点的峰值，用来定纵轴 */
  peak: number
}

/** 算出两条线的点。scale 是当前纵轴上限（字节/秒）。 */
export function waveGeometry(
  data: RatePoint[],
  now: number,
  width: number,
  height: number,
  scale: number,
  padTop = 6,
  // 零速时线贴着底边，右端「此刻」的光晕（半径 6）会被 svg 边界和左侧渐隐的 mask 切掉下半截，看着像一小团云
  padBottom = 7,
): WaveGeometry {
  const interval = intervalOf(data)
  const lag = interval * 2
  const perPx = width / WINDOW_MS
  const xOf = (t: number) => width - (now - lag - t) * perPx
  const usable = height - padTop - padBottom
  const baseline = padTop + usable
  const yOf = (v: number) => baseline - Math.min(1.05, v / scale) * usable

  if (data.length === 0) {
    const flat: Point[] = [
      [-4, baseline],
      [width + 4, baseline],
    ]
    return { rx: flat, tx: flat, peak: 0 }
  }

  /*
   * 在时间轴上补三个假点，跟真数据一起平移，曲线的形状就只由时间决定：
   * - 最早的采样之前补两个 0：热点刚开、数据还没铺满窗口时，曲线从底线升起来，而且这段平线跟着一起走；
   * - 最新的采样之后一个间隔补一个「保持」点（值不变）：下一帧迟到时，线平平地延伸到右边缘，
   *   等真数据到了只是把这个点的值换掉——它这时还在画面外，看不出来。
   */
  const first = data[0]
  const last = data[data.length - 1]
  const series: RatePoint[] = [
    { t: first.t - WINDOW_MS - 4 * interval, rx: 0, tx: 0 },
    { t: first.t - interval, rx: 0, tx: 0 },
    ...data,
    { t: last.t + interval, rx: last.rx, tx: last.tx },
  ]

  // 只取画面里的点。左边多留两个：跨过左边缘的那一段，两端切线都要看得到它们的左邻点，
  // 最老的点被丢掉时才不会改动画面里的曲线
  let from = 0
  while (from + 2 < series.length && xOf(series[from + 2].t) < 0) from += 1
  const visible = series.slice(from)

  let peak = 0
  for (const point of visible) {
    const x = xOf(point.t)
    if (x >= 0 && x <= width) peak = Math.max(peak, point.rx, point.tx)
  }

  let rx: Point[] = visible.map((point) => [xOf(point.t), yOf(point.rx)] as const)
  let tx: Point[] = visible.map((point) => [xOf(point.t), yOf(point.tx)] as const)

  // 迟到得太久，连「保持」点都滑进了画布：再补一个贴右边缘的点（同样是平的，衔接无缝）
  const end = rx[rx.length - 1]
  if (end[0] < width) {
    rx = [...rx, [width + 4, end[1]]]
    tx = [...tx, [width + 4, tx[tx.length - 1][1]]]
  }
  return { rx, tx, peak }
}
