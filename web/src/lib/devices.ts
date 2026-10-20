import type { ClientInfo, DeviceKind, DeviceRecord } from '@/lib/api'

/**
 * 设备的统一视图。
 *
 * 在线设备来自 state.clients（带实时速率），全部设备来自 /api/devices（带离线档案）。
 * 页面上不想到处判断「这是哪一种」，所以合成一个形状：在线的以实时数据为准，档案补齐其余字段。
 */
export interface DeviceView {
  /** 稳定标识：优先 MAC，读不到 MAC 时退回 client.id */
  key: string
  mac: string | null
  name: string
  kind: DeviceKind
  kindLabel: string
  model: string | null
  evidence: string | null
  ip: string | null
  online: boolean
  group: string | null
  tags: string[]
  rxRate: number
  txRate: number
  /** 本次连接的流量；离线或统计不可用时为 null */
  sessionBytes: number | null
  sessionRx: number
  sessionTx: number
  lifetimeBytes: number
  connectedMillis: number
  firstSeenAt: number
  lastSeenAt: number
  trafficAvailable: boolean
}

/** 低于这个速率算「空闲」。后台心跳、推送这类零碎流量不该让设备看起来在忙。 */
export const IDLE_RATE = 1024

export const totalRate = (device: Pick<DeviceView, 'rxRate' | 'txRate'>) =>
  device.rxRate + device.txRate

export const isIdle = (device: DeviceView) => device.online && totalRate(device) < IDLE_RATE

export function fromClient(client: ClientInfo, record?: DeviceRecord): DeviceView {
  return {
    key: client.mac ?? client.id,
    mac: client.mac,
    name: client.name?.trim() || record?.name || '未命名设备',
    kind: client.kind ?? 'UNKNOWN',
    kindLabel: client.kindLabel || record?.kindLabel || '未知设备',
    model: client.model ?? record?.model ?? null,
    evidence: client.kindEvidence,
    ip: client.ip,
    online: true,
    group: client.group,
    tags: client.tags ?? [],
    rxRate: client.trafficAvailable ? client.rxRate : 0,
    txRate: client.trafficAvailable ? client.txRate : 0,
    sessionBytes: client.trafficAvailable ? client.rxBytes + client.txBytes : null,
    sessionRx: client.rxBytes,
    sessionTx: client.txBytes,
    lifetimeBytes: client.lifetimeRxBytes + client.lifetimeTxBytes,
    connectedMillis: client.connectedMillis,
    firstSeenAt: client.firstSeenAt || record?.firstSeenAt || 0,
    lastSeenAt: client.lastSeenAt || record?.lastSeenAt || 0,
    trafficAvailable: client.trafficAvailable,
  }
}

export function fromRecord(record: DeviceRecord): DeviceView {
  return {
    key: record.mac,
    mac: record.mac,
    name: record.name?.trim() || '未命名设备',
    kind: record.kind ?? 'UNKNOWN',
    kindLabel: record.kindLabel || '未知设备',
    model: record.model,
    evidence: null,
    ip: record.lastIp,
    online: false,
    group: record.group,
    tags: record.tags ?? [],
    rxRate: 0,
    txRate: 0,
    sessionBytes: null,
    sessionRx: 0,
    sessionTx: 0,
    lifetimeBytes: record.lifetimeRxBytes + record.lifetimeTxBytes,
    connectedMillis: 0,
    firstSeenAt: record.firstSeenAt,
    lastSeenAt: record.lastSeenAt,
    trafficAvailable: false,
  }
}

/** 在线设备的视图：用档案补齐首次出现时间等字段。 */
export function onlineViews(clients: ClientInfo[], records: DeviceRecord[] | undefined): DeviceView[] {
  const recordByMac = new Map((records ?? []).map((record) => [record.mac.toLowerCase(), record]))
  return clients.map((client) =>
    fromClient(client, client.mac ? recordByMac.get(client.mac.toLowerCase()) : undefined),
  )
}

/**
 * 合并在线与档案：在线状态以 state.clients 为准（档案里的 online 可能慢半拍）。
 * 在线的保持传进来的顺序排在前面，离线的按最后在线时间倒序接在后面。
 */
export function mergeDevices(online: DeviceView[], records: DeviceRecord[] | undefined): DeviceView[] {
  const onlineKeys = new Set(online.map((device) => device.key.toLowerCase()))
  const offline = (records ?? [])
    .filter((record) => !onlineKeys.has(record.mac.toLowerCase()))
    .map(fromRecord)
    .sort((a, b) => b.lastSeenAt - a.lastSeenAt)
  return [...online, ...offline]
}

/** 搜索：名字、IP、MAC、型号、分组、标签都能搜。 */
export function matchesQuery(device: DeviceView, query: string): boolean {
  const q = query.trim().toLowerCase()
  if (!q) return true
  const haystack = [
    device.name,
    device.ip,
    device.mac,
    device.model,
    device.kindLabel,
    device.group,
    ...device.tags,
  ]
    .filter(Boolean)
    .join(' ')
    .toLowerCase()
  return haystack.includes(q)
}
