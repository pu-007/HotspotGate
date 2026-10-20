/**
 * 格式化工具。字节口径与 App 端 Formatters.kt 一致：1024 进制，单位 B / KB / MB / GB / TB。
 * 文案规范：数字和单位之间空一格（`2.4 MB/s`、`3 台`）。
 */

const BYTE_UNITS = ['KB', 'MB', 'GB', 'TB']

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '—'
  if (bytes < 1024) return `${Math.round(bytes)} B`

  let value = bytes / 1024
  let unitIndex = 0
  while (value >= 1024 && unitIndex < BYTE_UNITS.length - 1) {
    value /= 1024
    unitIndex += 1
  }
  return `${value >= 100 ? value.toFixed(0) : value.toFixed(1)} ${BYTE_UNITS[unitIndex]}`
}

/** 上限、套餐这类「整数」容量：`80 GB` 而不是 `80.0 GB`。读数类的值别用它，宽度会跳。 */
export function formatLimit(bytes: number): string {
  return formatBytes(bytes).replace(/\.0 /, ' ')
}

/** 把字节/秒格式化成 `1.2 MB/s`。0 就显示 `0 B/s`——速率为零本身也是有效信息。 */
export function formatRate(bytesPerSecond: number): string {
  if (!Number.isFinite(bytesPerSecond) || bytesPerSecond <= 0) return '0 B/s'
  return `${formatBytes(bytesPerSecond)}/s`
}

/**
 * 把「数字 单位」拆成两段，给「数字大、单位小一号淡一档」的排版用。
 * `2.4 MB/s` → ['2.4', 'MB/s']；没有空格的整串当数字。
 */
export function splitUnit(text: string): [string, string] {
  const index = text.lastIndexOf(' ')
  if (index < 0) return [text, '']
  return [text.slice(0, index), text.slice(index + 1)]
}

/** 毫秒时长格式化成「3 小时 12 分」这样的短文本。 */
export function formatDuration(millis: number): string {
  if (!Number.isFinite(millis) || millis <= 0) return '—'

  const totalSeconds = Math.floor(millis / 1000)
  const days = Math.floor(totalSeconds / 86400)
  const hours = Math.floor((totalSeconds % 86400) / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60

  if (days > 0) return hours > 0 ? `${days} 天 ${hours} 小时` : `${days} 天`
  if (hours > 0) return minutes > 0 ? `${hours} 小时 ${minutes} 分` : `${hours} 小时`
  if (minutes > 0) return `${minutes} 分钟`
  return `${seconds} 秒`
}

/** 秒表式时长：`02:03:11`，超过一天前面加「3 天」。给运行时长这种需要秒针走的读数用。 */
export function formatClock(millis: number): { days: number; clock: string } {
  const safe = Number.isFinite(millis) && millis > 0 ? millis : 0
  const totalSeconds = Math.floor(safe / 1000)
  const days = Math.floor(totalSeconds / 86400)
  const hours = Math.floor((totalSeconds % 86400) / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return { days, clock: `${pad(hours)}:${pad(minutes)}:${pad(seconds)}` }
}

const pad = (value: number) => String(value).padStart(2, '0')

/** `8月3日 16:42`；当天的省掉日期。 */
export function formatDateTime(timestamp: number, now = Date.now()): string {
  if (!timestamp) return '—'
  const date = new Date(timestamp)
  const time = `${pad(date.getHours())}:${pad(date.getMinutes())}`
  if (isSameDay(date, new Date(now))) return `今天 ${time}`
  return `${date.getMonth() + 1}月${date.getDate()}日 ${time}`
}

/** `10月14日`，不带时间。 */
export function formatDate(timestamp: number): string {
  if (!timestamp) return '—'
  const date = new Date(timestamp)
  return `${date.getMonth() + 1}月${date.getDate()}日`
}

export function formatTime(timestamp: number): string {
  const date = new Date(timestamp)
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function isSameDay(a: Date, b: Date) {
  return (
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate()
  )
}

/**
 * 相对时间：「刚刚」「5 分钟前」「3 小时前」「2 天前」，再远就给日期。
 * `now` 传服务端时钟（见 GateContext 的 serverNow），手机和电脑时钟差几分钟时不会显示「-3 分钟前」。
 */
export function formatRelative(timestamp: number, now = Date.now()): string {
  if (!timestamp) return '—'
  const diff = Math.max(0, now - timestamp)
  const minutes = Math.floor(diff / 60_000)
  if (minutes < 1) return '刚刚'
  if (minutes < 60) return `${minutes} 分钟前`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} 小时前`
  const days = Math.floor(hours / 24)
  if (days < 30) return `${days} 天前`
  return formatDate(timestamp)
}

export function formatPercent(ratio: number): string {
  if (!Number.isFinite(ratio)) return '—'
  const percent = ratio * 100
  if (percent > 0 && percent < 1) return '<1%'
  return `${Math.round(percent)}%`
}

/**
 * 图表坐标轴用的紧凑写法：`76M`、`1.2G`。
 * 轴上空间有限，`76.3 MB` 这种完整写法会把刻度挤没。
 */
export function formatBytesCompact(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0'
  const units = ['B', 'K', 'M', 'G', 'T']
  let value = bytes
  let unitIndex = 0
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024
    unitIndex += 1
  }
  const text = value >= 10 || unitIndex === 0 ? value.toFixed(0) : value.toFixed(1).replace(/\.0$/, '')
  return `${text}${units[unitIndex]}`
}

/** 问候语：按本地时间分早上 / 中午 / 下午 / 晚上。 */
export function greeting(date = new Date()): string {
  const hour = date.getHours()
  if (hour < 5) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 13) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
}

const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六']

export function formatToday(date = new Date()): string {
  return `${date.getMonth() + 1}月${date.getDate()}日 星期${WEEKDAYS[date.getDay()]}`
}

/** 去掉地址里的协议头，界面上显示 `gate.lan:8080` 而不是 `http://gate.lan:8080`。 */
export function stripProtocol(url: string): string {
  return url.replace(/^https?:\/\//, '').replace(/\/$/, '')
}
