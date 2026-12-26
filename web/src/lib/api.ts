/**
 * 与 Kotlin 端 StateJson 一一对应的响应类型与接口封装。
 * 契约见 docs/design-system.md 第 10 节。
 */

export type DeviceKind =
  | 'IPHONE'
  | 'IPAD'
  | 'MAC'
  | 'ANDROID'
  | 'WINDOWS'
  | 'LINUX'
  | 'APPLE_OTHER'
  | 'UNKNOWN'

export interface HotspotInfo {
  enabled: boolean
  busy: boolean
  ssid: string
  /** 显示名，例如「WPA2」 */
  security: string
  /** 机器可读的加密方式，对应 Kotlin 的 SecurityType.name。 */
  securityValue: string
  /** 显示名（短），例如「5 GHz」 */
  band: string
  /** 机器可读的频段，对应 `cmd wifi start-softap` 的 -b 参数：2 | 5 | any。 */
  bandValue: string
  gatewayIp: string | null
  interface: string | null
  /** IP 入口，例如 http://10.222.39.193:8080 */
  webUrl: string | null
  /** 固定域名入口，例如 http://gate.lan:8080；未开启或未就绪为 null。 */
  domainUrl: string | null
  clientCount: number
  rootAvailable: boolean
  batteryPercent: number
  batteryCharging: boolean
  batteryPlugged: boolean
  /** 前台服务已连续运行的毫秒数。0 表示服务尚未起来。 */
  uptimeMs: number
  error: string | null
}

export interface AccessInfo {
  domain: string
  domainEnabled: boolean
  /** 域名解析已经在热点网段里生效 */
  domainActive: boolean
  /** 开着却没生效时的原因，例如 53 端口被占用 */
  domainError: string | null
  port: number
  /** Web 后台是否开着登录保护。账号密码只能在手机 App 上设。 */
  authEnabled: boolean
}

export interface TrafficInfo {
  /** 本次热点会话的下行累计：客户端下载的字节数 */
  totalRx: number
  /** 本次热点会话的上行累计 */
  totalTx: number
  /** 实时速率，字节/秒，服务端已平滑 */
  rxRate: number
  txRate: number
  /** 今日 0 点起热点转发量 */
  todayRx: number
  todayTx: number
  perClientAvailable: boolean
  /** 服务端采样时刻（手机时钟），前端拿它估算两端时钟差 */
  capturedAt: number
}

/** 实时波形用的速率采样，升序，覆盖最近约 3 分钟。 */
export interface RatePoint {
  t: number
  rx: number
  tx: number
}

export interface ClientInfo {
  id: string
  name: string | null
  ip: string
  mac: string | null
  connectedMillis: number
  firstSeenAt: number
  lastSeenAt: number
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

export type QuotaPeriod = 'MONTHLY' | 'ROLLING_30D' | 'MANUAL'

export const PERIOD_LABELS: Record<QuotaPeriod, string> = {
  MONTHLY: '每月账单日重置',
  ROLLING_30D: '每 30 天滚动',
  MANUAL: '仅手动重置',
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
  /** 统计周期。旧版后端没有这个字段，所以前端按可选处理 */
  period?: QuotaPeriod
  /** 按月重置时的账单日（1–28） */
  resetDay?: number
  /**
   * 有没有注册上网络。false 时（没信号、欠费停机）制式和信号都没有意义，
   * 卡名照样用 carrierName（后端按运营商代码推断）。旧版后端没有这个字段，按「在服务」处理。
   */
  inService?: boolean
}

export interface GateSettings {
  autoStartOnBoot: boolean
  autoEnableHotspot: boolean
  keepHotspotAlive: boolean
  /** 关掉 tethering 硬件加速，换取准确的分设备流量 */
  preciseClientTraffic: boolean
  refreshIntervalMs: number
}

export interface ServerInfo {
  port: number
  refreshIntervalMs: number
  version: string
}

export interface GateState {
  hotspot: HotspotInfo
  access: AccessInfo
  traffic: TrafficInfo
  rates: RatePoint[]
  clients: ClientInfo[]
  sims: SimInfo[]
  settings: GateSettings
  server: ServerInfo
}

/** `/api/devices`：全部设备档案（含离线），按最后在线时间倒序。 */
export interface DeviceRecord {
  mac: string
  name: string
  kind: DeviceKind
  kindLabel: string
  model: string | null
  group: string | null
  tags: string[]
  lastIp: string | null
  firstSeenAt: number
  lastSeenAt: number
  online: boolean
  lifetimeRxBytes: number
  lifetimeTxBytes: number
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
  kind: DeviceKind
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

export const RANGE_MS: Record<TimeRange, number> = {
  '1h': 3_600_000,
  '6h': 6 * 3_600_000,
  '24h': 24 * 3_600_000,
  '7d': 7 * 24 * 3_600_000,
  '30d': 30 * 24 * 3_600_000,
}

const DEFAULT_SETTINGS: GateSettings = {
  autoStartOnBoot: true,
  autoEnableHotspot: true,
  keepHotspotAlive: true,
  preciseClientTraffic: false,
  refreshIntervalMs: 2000,
}

/**
 * 给缺字段的响应补默认值。
 *
 * 前后端是分开升级的：手机上的 App 还没更新时，新前端拿到的是旧结构，
 * 少一个 rates / settings 就整页白屏，不值当。这里兜一层，缺什么补什么。
 */
export function normalizeState(raw: unknown): GateState {
  const input = (raw ?? {}) as Partial<GateState> & Record<string, unknown>
  const hotspot = (input.hotspot ?? {}) as Partial<HotspotInfo>
  const traffic = (input.traffic ?? {}) as Partial<TrafficInfo>
  const server = (input.server ?? {}) as Partial<ServerInfo>
  const settings = { ...DEFAULT_SETTINGS, ...(input.settings ?? {}) } as GateSettings
  const access = (input.access ?? {}) as Partial<AccessInfo>

  return {
    hotspot: {
      enabled: false,
      busy: false,
      ssid: '',
      security: '',
      securityValue: 'WPA2',
      band: '',
      bandValue: '5',
      gatewayIp: null,
      interface: null,
      webUrl: null,
      domainUrl: null,
      clientCount: 0,
      rootAvailable: true,
      batteryPercent: 0,
      batteryCharging: false,
      batteryPlugged: false,
      uptimeMs: 0,
      error: null,
      ...hotspot,
    },
    access: {
      domain: '',
      domainEnabled: false,
      domainActive: false,
      domainError: null,
      port: server.port ?? 8080,
      authEnabled: false,
      ...access,
    },
    traffic: {
      totalRx: 0,
      totalTx: 0,
      rxRate: 0,
      txRate: 0,
      todayRx: 0,
      todayTx: 0,
      perClientAvailable: true,
      capturedAt: 0,
      ...traffic,
    },
    rates: Array.isArray(input.rates) ? input.rates : [],
    clients: (Array.isArray(input.clients) ? (input.clients as Partial<ClientInfo>[]) : []).map(
      (client) =>
        ({
          firstSeenAt: 0,
          lastSeenAt: 0,
          ...client,
          tags: client.tags ?? [],
        }) as ClientInfo,
    ),
    sims: Array.isArray(input.sims) ? input.sims : [],
    settings,
    server: {
      port: 8080,
      refreshIntervalMs: settings.refreshIntervalMs,
      version: '',
      ...server,
    },
  }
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
  let response: Response
  try {
    response = await fetch(url, {
      method: 'POST',
      // 必须显式写 charset：不写的话服务端按 ASCII 解，中文昵称会变乱码
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: body === undefined ? '{}' : JSON.stringify(body),
    })
  } catch {
    throw new Error('连不上手机，检查一下是否还连着热点')
  }
  if (!response.ok) {
    const payload = await response.json().catch(() => null)
    if (response.status === 401) throw new UnauthorizedError(payload?.error ?? undefined)
    throw new Error(payload?.error ?? `请求失败（${response.status}）`)
  }
}

export const fetchState = (signal?: AbortSignal) =>
  getJson<unknown>('/api/state', signal).then(normalizeState)

export const fetchHistory = (range: TimeRange, mac?: string, signal?: AbortSignal) =>
  getJson<TrafficSeries>(
    `/api/traffic/history?range=${range}${mac ? `&mac=${encodeURIComponent(mac)}` : ''}`,
    signal,
  )

export const fetchUsage = (range: TimeRange, signal?: AbortSignal) =>
  getJson<{ devices: DeviceUsage[] }>(`/api/traffic/usage?range=${range}`, signal).then((r) =>
    (r.devices ?? []).map((device) => ({ ...device, kind: device.kind ?? 'UNKNOWN' })),
  )

/** 全部设备档案（含离线），按最后在线时间倒序。 */
export const fetchDevices = (signal?: AbortSignal) =>
  getJson<{ devices: DeviceRecord[] }>('/api/devices', signal).then((r) =>
    (r.devices ?? []).map((device) => ({ ...device, tags: device.tags ?? [] })),
  )

// —— 热点 ——

/** 关闭热点。后端要求显式确认，避免误触直接切断服务。调用前必须先弹确认。 */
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
 * 改热点配置。热点开着时改动会重开热点，所有设备断开重连。
 *
 * `confirmed: true` 会带上 `confirm=yes`，那是「前端已经把后果讲清楚并拿到用户确认」的信号：
 * 只有弹过确认框才能传 true。热点关着时不需要确认，传 false——万一这期间有人在手机上
 * 把热点开了，后端会回 400 要求确认，调用方再补弹一次，而不是悄悄把热点重启掉。
 */
export const updateHotspotConfig = (input: HotspotConfigInput, options: { confirmed: boolean }) =>
  postJson(`/api/hotspot/config${options.confirmed ? '?confirm=yes' : ''}`, input)

/** 原样重开热点。同样要求调用方已经确认过。 */
export const restartHotspot = () => postJson('/api/hotspot/restart?confirm=yes')

// —— 设备 ——

export const renameDevice = (mac: string, nickname: string | null) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/rename`, { nickname })

export const setDeviceTags = (mac: string, tags: string[]) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/tags`, { tags })

export const setDeviceGroup = (mac: string, group: string | null) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/group`, { group })
export interface DhcpReservation {
  activeIp?: string | null
  available: boolean
  hookLoaded: boolean
  ip: string | null
  manual: boolean
  error?: string | null
}
export interface DhcpServiceStatus {
  checked: boolean
  available: boolean
  hookLoaded: boolean
}
export const fetchDhcpServiceStatus = (signal?: AbortSignal) =>
  getJson<DhcpServiceStatus>('/api/dhcp/status', signal)
export const fetchDhcpReservation = (mac: string, signal?: AbortSignal) =>
  getJson<DhcpReservation>(`/api/devices/${encodeURIComponent(mac)}/reservation`, signal)
export const setDhcpReservation = (mac: string, ip: string | null) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/reservation`, { ip })

/**
 * 忘记离线设备：删掉它的名字、标签、分组档案。在线设备后端返回 400。
 * 不可逆，调用前必须先弹确认；带 confirm=yes 和其它破坏性操作保持同一口径。
 */
export const forgetDevice = (mac: string) =>
  postJson(`/api/devices/${encodeURIComponent(mac)}/forget?confirm=yes`)

// —— 设置与访问 ——

/** 部分更新运行设置，即时生效。开关类设置不需要确认。 */
export const updateSettings = (partial: Partial<GateSettings>) =>
  postJson('/api/settings', partial)

/** 固定域名：开关与域名。域名不合法后端返回 400，错误原文直接展示。 */
export const updateDomain = (input: { enabled?: boolean; domain?: string }) =>
  postJson('/api/access/domain', input)

// —— SIM 卡管控 ——
// 会改变联网状态的操作都带 confirm=yes：热点的上游就挂在这上面，误触代价太大。
// 调用方必须先弹确认框。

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

/** 只写配置、不动联网状态，所以不需要确认。只传改了的字段。 */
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
