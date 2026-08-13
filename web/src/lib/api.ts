import type { DeviceKind } from '@/components/DeviceIcon'

/** 与 Kotlin 端 StateJson 一一对应的响应类型。 */
export interface HotspotInfo {
  enabled: boolean
  busy: boolean
  ssid: string
  security: string
  /** 机器可读的加密方式，对应 Kotlin 的 SecurityType.name。 */
  securityValue: string
  band: string
  /** 机器可读的频段，对应 `cmd wifi start-softap` 的 -b 参数。 */
  bandValue: string
  gatewayIp: string | null
  interface: string | null
  webUrl: string | null
  clientCount: number
  rootAvailable: boolean
  /** 前台服务已连续运行的毫秒数。0 表示服务尚未起来。 */
  uptimeMs: number
  error: string | null
}

export interface TrafficInfo {
  /** 下行总量：客户端下载的字节数 */
  totalRx: number
  /** 上行总量：客户端上传的字节数 */
  totalTx: number
  /** 实时速率，字节/秒 */
  rxRate: number
  txRate: number
  perClientAvailable: boolean
  capturedAt: number
}

export interface ClientInfo {
  id: string
  name: string | null
  ip: string
  mac: string | null
  connectedMillis: number
  rxBytes: number
  txBytes: number
  rxRate: number
  txRate: number
  lifetimeRxBytes: number
  lifetimeTxBytes: number
  trafficAvailable: boolean
  online: boolean
  kind: DeviceKind
  kindLabel: string
  kindEvidence: string | null
  model: string | null
  group: string | null
  tags: string[]
}

export interface QuotaInfo {
  enabled: boolean
  limitBytes: number
  consumedBytes: number
  remainingBytes: number
  usedRatio: number
  periodStartAt: number
  periodEndAt: number
  breached: boolean
  breachedAt: number
}

export interface SimInfo {
  subId: number
  slotIndex: number
  carrierName: string
  displayName: string
  generation: 'NR' | 'LTE' | 'WCDMA' | 'GSM' | 'UNKNOWN'
  generationLabel: string
  signalLevel: number
  signalDbm: number | null
  signalLabel: string
  isDefaultData: boolean
  dataEnabled: boolean
  preference: 'PREFER_5G' | 'LTE_ONLY'
  preferenceLabel: string
  /** 制式清单比出厂默认少了东西，这张卡少了几档回落 */
  radioDegraded: boolean
  /** 当前开着哪些制式，例如「2G/3G/4G/5G」 */
  radioSummary: string
  /** 驻在 5G 上但信号弱到该考虑退回 4G */
  weakOn5g: boolean
  consumedBytes: number
  limitBytes: number
  remainingBytes: number
  usedRatio: number
  quotaEnabled: boolean
  breached: boolean
  periodStartAt: number
  periodEndAt: number
}

export type QuotaPeriod = 'MONTHLY' | 'ROLLING_30D' | 'MANUAL'

export const PERIOD_LABELS: Record<QuotaPeriod, string> = {
  MONTHLY: '每月账单日重置',
  ROLLING_30D: '每 30 天滚动',
  MANUAL: '仅手动重置',
}

export interface GateState {
  hotspot: HotspotInfo
  traffic: TrafficInfo
  clients: ClientInfo[]
  quota: QuotaInfo | null
  sims: SimInfo[]
  server: {
    port: number
    refreshIntervalMs: number
  }
}

export interface TrafficPoint {
  t: number
  rx: number
  tx: number
}

export interface TrafficSeries {
  bucketMs: number
  points: TrafficPoint[]
}

export interface DeviceUsage {
  mac: string
  name: string
  rx: number
  tx: number
  total: number
}

export type TimeRange = '1h' | '6h' | '24h' | '7d' | '30d'

export const RANGE_LABELS: Record<TimeRange, string> = {
  '1h': '最近 1 小时',
  '6h': '最近 6 小时',
  '24h': '最近 24 小时',
  '7d': '最近 7 天',
  '30d': '最近 30 天',
}

/**
 * 会话失效。调用方据此把页面切回登录态，而不是弹一个「请求失败」了事。
 *
 * 保留服务端原文：登录接口的 401 说的是「用户名或密码不对」，
 * 一律改写成「需要登录」的话，输错密码的人会看到一句驴唇不对马嘴的提示。
 */
export class UnauthorizedError extends Error {
  constructor(message = '需要登录') {
    super(message)
    this.name = 'UnauthorizedError'
  }
}

async function getJson<T>(url: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(url, { signal, cache: 'no-store' })
  if (response.status === 401) throw new UnauthorizedError()
  if (!response.ok) throw new Error(`请求 ${url} 返回 ${response.status}`)
  return (await response.json()) as T
}

async function postJson(url: string, body?: unknown): Promise<void> {
  const response = await fetch(url, {
    method: 'POST',
    // 必须显式写 charset：不写的话服务端按 ASCII 解，中文昵称会变乱码
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
    body: body === undefined ? '{}' : JSON.stringify(body),
  })
  if (!response.ok) {
    const payload = await response.json().catch(() => null)
    if (response.status === 401) throw new UnauthorizedError(payload?.error ?? undefined)
    throw new Error(payload?.error ?? `请求失败（${response.status}）`)
  }
}

export const fetchState = (signal?: AbortSignal) => getJson<GateState>('/api/state', signal)

export const fetchHistory = (range: TimeRange, mac?: string, signal?: AbortSignal) =>
  getJson<TrafficSeries>(
    `/api/traffic/history?range=${range}${mac ? `&mac=${encodeURIComponent(mac)}` : ''}`,
    signal,
  )

export const fetchUsage = (range: TimeRange, signal?: AbortSignal) =>
  getJson<{ devices: DeviceUsage[] }>(`/api/traffic/usage?range=${range}`, signal)

/** 关闭热点。后端要求显式确认，避免误触直接切断服务。 */
export const disableHotspot = () => postJson('/api/hotspot/disable?confirm=yes')
export const enableHotspot = () => postJson('/api/hotspot/enable')

export interface HotspotConfigInput {
  ssid?: string
  /** 留空表示不动密码——页面上并不显示当前密码，空字符串不等于「清空密码」。 */
  password?: string
  band?: string
  security?: string
}

/**
 * 改热点配置。改动会重开热点，所有设备断开重连。
 *
 * `confirm=yes` 是「前端已经把后果讲清楚并拿到用户确认」的信号，
 * 调用方必须先弹过确认框才能调它，别在按钮上直接接这个函数。
 */
export const updateHotspotConfig = (input: HotspotConfigInput) =>
  postJson('/api/hotspot/config?confirm=yes', input)

/** 原样重开热点。同样要求调用方已经确认过。 */
export const restartHotspot = () => postJson('/api/hotspot/restart?confirm=yes')

export const renameDevice = (mac: string, nickname: string | null) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/rename`, { nickname })

export const setDeviceTags = (mac: string, tags: string[]) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/tags`, { tags })

export const setDeviceGroup = (mac: string, group: string | null) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/group`, { group })

export const resetQuota = () => postJson('/api/quota/reset?confirm=yes')
export const restoreMobileData = () => postJson('/api/quota/restore?confirm=yes')

// —— SIM 卡管控 ——
// 会改变联网状态的操作都带 confirm=yes：热点的上游就挂在这上面，误触代价太大

export const setSimData = (subId: number, enabled: boolean) =>
  postJson(`/api/sim/${subId}/data?confirm=yes`, { enabled })

export const setSimPreference = (subId: number, preference: 'PREFER_5G' | 'LTE_ONLY') =>
  postJson(`/api/sim/${subId}/preference?confirm=yes`, { preference })

export const setDefaultDataSim = (subId: number) =>
  postJson(`/api/sim/${subId}/default-data?confirm=yes`)

export const restoreSimData = (subId: number) =>
  postJson(`/api/sim/${subId}/restore?confirm=yes`)

/**
 * 校准已用量（清零就是传 0）。
 *
 * 没有做成「一点就清零」的接口：那是不可逆操作，界面上走的是
 * 「填数字 → 点保存」两步，本身就构成确认。
 */
export const setSimUsage = (subId: number, bytes: number) =>
  postJson(`/api/sim/${subId}/usage`, { bytes })

/** 只写配置、不动联网状态，所以不需要确认。 */
export const setSimQuota = (
  subId: number,
  payload: {
    enabled?: boolean
    limitBytes?: number
    period?: QuotaPeriod
    resetDay?: number
  },
) => postJson(`/api/sim/${subId}/quota`, payload)

// —— 登录 ——

/** 后台是否开着访问控制。未登录也能问，但它只回一个布尔值，不吐用户名。 */
export const fetchAuthRequired = () =>
  getJson<{ required: boolean }>('/api/auth/session').then((r) => r.required)

export const login = (username: string, password: string) =>
  postJson('/api/auth/login', { username, password })

export const logout = () => postJson('/api/auth/logout')
