/**
 * 开发用 Mock 后端（只在 `vite` dev server 里生效，不会进构建产物）。
 *
 * 没设置 HOTSPOT_DEV_TARGET 时启用：不连真机也能把每个页面、每种状态调到满意。
 * 场景用页面 URL 参数切换（mock 从请求的 Referer 里读）：
 *   ?mock=off     热点已关闭
 *   ?mock=auth    需要登录（admin / 12345678）
 *   ?mock=alerts  各种告警：SIM 超限 / 制式残缺 / 5G 弱、分设备流量不可用、域名没生效
 *   ?mock=flaky   一半的写操作会失败，用来看乐观更新的回滚
 * 每个场景各有一份内存状态，改名、改设置、开关热点都会在下一帧推送里体现。
 */
import { randomBytes } from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'

type Scenario = 'default' | 'off' | 'auth' | 'alerts' | 'flaky'
const SCENARIOS: Scenario[] = ['default', 'off', 'auth', 'alerts', 'flaky']

type Kind = 'IPHONE' | 'IPAD' | 'MAC' | 'ANDROID' | 'WINDOWS' | 'LINUX' | 'APPLE_OTHER' | 'UNKNOWN'

const KB = 1024
const MB = 1024 * KB
const GB = 1024 * MB
const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

interface MockDevice {
  mac: string
  detectedName: string
  nickname: string | null
  kind: Kind
  kindLabel: string
  model: string | null
  evidence: string | null
  ip: string
  reservationIp?: string | null
  group: string | null
  tags: string[]
  firstSeenAt: number
  lastSeenAt: number
  online: boolean
  connectedAt: number
  /** 活跃时的典型速率（B/s），历史曲线按它的三成算平均 */
  profile: { rx: number; tx: number; burst: number; idle?: boolean }
  rxRate: number
  txRate: number
  target: { rx: number; tx: number; until: number }
  sessionRx: number
  sessionTx: number
  lifetimeRx: number
  lifetimeTx: number
}

interface MockSim {
  subId: number
  slotIndex: number
  carrierName: string
  displayName: string
  generation: 'NR' | 'LTE' | 'WCDMA' | 'GSM' | 'UNKNOWN'
  supports5g: boolean
  /** 有没有注册上网络 */
  inService: boolean
  signalDbm: number
  isDefaultData: boolean
  dataEnabled: boolean
  preference: 'PREFER_5G' | 'LTE_ONLY'
  radioDegraded: boolean
  weakOn5g: boolean
  consumedBytes: number
  limitBytes: number
  quotaEnabled: boolean
  breached: boolean
  period: 'MONTHLY' | 'ROLLING_30D' | 'MANUAL'
  resetDay: number
}

interface World {
  scenario: Scenario
  serviceStartedAt: number
  hotspot: {
    enabled: boolean
    busy: boolean
    ssid: string
    password: string
    security: 'WPA2' | 'WPA3_TRANSITION' | 'WPA3' | 'OPEN'
    band: '5' | '2' | 'any'
    error: string | null
  }
  access: {
    domain: string
    domainEnabled: boolean
    domainActive: boolean
    domainError: string | null
    port: number
    authEnabled: boolean
  }
  settings: {
    autoStartOnBoot: boolean
    autoEnableHotspot: boolean
    keepHotspotAlive: boolean
    preciseClientTraffic: boolean
    refreshIntervalMs: number
  }
  perClientAvailable: boolean
  devices: MockDevice[]
  sims: MockSim[]
  rates: Array<{ t: number; rx: number; tx: number }>
  totalRx: number
  totalTx: number
  todayRx: number
  todayTx: number
  today: string
  sessions: Set<string>
  streams: Set<ServerResponse>
  unreachableUntil: number
  timer: ReturnType<typeof setTimeout> | null
  lastTick: number
}

const SECURITY_LABELS = { WPA2: 'WPA2', WPA3_TRANSITION: 'WPA2/WPA3 混合', WPA3: 'WPA3', OPEN: '开放' }
const BAND_LABELS = { '5': '5 GHz', '2': '2.4 GHz', any: '自动' }
const GATEWAY = '10.222.39.193'

// —— 可复现的伪随机：同一个桶每次算出来一样，历史曲线不会每次刷新都变形 ——

function hash(text: string): number {
  let h = 2166136261
  for (let i = 0; i < text.length; i += 1) {
    h ^= text.charCodeAt(i)
    h = Math.imul(h, 16777619)
  }
  h ^= h >>> 13
  h = Math.imul(h, 0x5bd1e995)
  h ^= h >>> 15
  return (h >>> 0) / 4294967295
}

/** 一天里的活跃度：凌晨最低，晚上最高。 */
function diurnal(t: number): number {
  const date = new Date(t)
  const hour = date.getHours() + date.getMinutes() / 60
  const bump = (center: number, width: number, height: number) =>
    height * Math.exp(-((hour - center) ** 2) / (2 * width ** 2))
  return 0.08 + bump(10.5, 1.8, 0.55) + bump(15.5, 2.2, 0.65) + bump(21, 1.9, 1.1)
}

/** 某台设备在某个桶里用掉的流量。 */
function bucketUsage(device: MockDevice, start: number, bucketMs: number, now: number) {
  const until = device.online ? now : device.lastSeenAt
  const end = Math.min(start + bucketMs, until)
  if (end <= start || start + bucketMs < device.firstSeenAt) return { rx: 0, tx: 0 }
  const seconds = (end - Math.max(start, device.firstSeenAt)) / 1000
  if (seconds <= 0) return { rx: 0, tx: 0 }
  if (device.profile.idle) {
    const trickle = 300 + 900 * hash(`${device.mac}|idle|${Math.floor(start / (10 * MINUTE))}`)
    return { rx: trickle * seconds, tx: trickle * 0.4 * seconds }
  }
  // 平滑的「活跃度」：每 40 分钟一个随机节点，节点之间平滑插值，曲线才像真实的用网起伏
  const knotMs = 40 * MINUTE
  const knot = Math.floor(start / knotMs)
  const frac = (start - knot * knotMs) / knotMs
  const ease = frac * frac * (3 - 2 * frac)
  const a = hash(`${device.mac}|knot|${knot}`)
  const b = hash(`${device.mac}|knot|${knot + 1}`)
  const activity = a + (b - a) * ease
  // 偶尔来一段下载：持续十几分钟的平台，而不是一根针
  const burstBlock = Math.floor(start / (20 * MINUTE))
  const burst = hash(`${device.mac}|burst|${burstBlock}`) > 0.94 ? 2.2 : 1
  const jitter = 0.88 + 0.24 * hash(`${device.mac}|${start}`)
  const level = Math.max(0.04, activity ** 1.6) * burst * jitter * diurnal(start)
  return {
    rx: device.profile.rx * 0.07 * level * seconds,
    tx: device.profile.tx * 0.07 * level * seconds,
  }
}

function series(world: World, rangeMs: number, mac: string | null) {
  const now = Date.now()
  const bucketMs = rangeMs <= HOUR ? 10_000 : rangeMs <= DAY ? MINUTE : HOUR
  const start = Math.floor((now - rangeMs) / bucketMs) * bucketMs
  const devices = world.devices.filter((device) => !mac || device.mac === mac)
  const points: Array<{ t: number; rx: number; tx: number }> = []
  for (let t = start; t <= now; t += bucketMs) {
    let rx = 0
    let tx = 0
    for (const device of devices) {
      const usage = bucketUsage(device, t, bucketMs, now)
      rx += usage.rx
      tx += usage.tx
    }
    points.push({ t, rx: Math.round(rx), tx: Math.round(tx) })
  }
  return { bucketMs, points }
}

function sumRange(world: World, from: number, to: number, mac?: string) {
  let rx = 0
  let tx = 0
  for (const device of world.devices) {
    if (mac && device.mac !== mac) continue
    for (let t = from; t < to; t += MINUTE) {
      const usage = bucketUsage(device, t, Math.min(MINUTE, to - t), to)
      rx += usage.rx
      tx += usage.tx
    }
  }
  return { rx, tx }
}

// —— 初始数据 ——

function createDevices(now: number): MockDevice[] {
  const base = (
    mac: string,
    detectedName: string,
    kind: Kind,
    kindLabel: string,
    model: string | null,
    evidence: string | null,
    ip: string,
    profile: MockDevice['profile'],
    extra: Partial<MockDevice>,
  ): MockDevice => ({
    mac,
    detectedName,
    nickname: null,
    kind,
    kindLabel,
    model,
    evidence,
    ip,
    group: null,
    tags: [],
    firstSeenAt: now - 21 * DAY,
    lastSeenAt: now,
    online: true,
    connectedAt: now - HOUR,
    profile,
    rxRate: profile.idle ? 400 : profile.rx * 0.6,
    txRate: profile.idle ? 160 : profile.tx * 0.6,
    target: { rx: profile.rx, tx: profile.tx, until: 0 },
    sessionRx: 0,
    sessionTx: 0,
    lifetimeRx: 0,
    lifetimeTx: 0,
    ...extra,
  })

  return [
    base('3c:22:fb:8a:41:0e', 'MacBook Air', 'MAC', 'Mac', 'MacBookAir10,1', 'mDNS 设备型号 + 浏览器 UA', '10.222.39.135',
      { rx: 2.1 * MB, tx: 160 * KB, burst: 7.5 * MB }, { connectedAt: now - (HOUR + 52 * MINUTE), tags: ['常用'], firstSeenAt: now - 26 * DAY }),
    base('a4:83:e7:2c:91:5d', '小明的 iPhone', 'IPHONE', 'iPhone', 'iPhone15,2', 'DHCP 主机名 + 浏览器 UA', '10.222.39.142',
      { rx: 420 * KB, tx: 56 * KB, burst: 2.6 * MB }, { connectedAt: now - 47 * MINUTE, group: '家人', firstSeenAt: now - 18 * DAY }),
    base('f0:2f:4b:13:7a:c2', 'iPad Air', 'IPAD', 'iPad', 'iPad13,16', 'mDNS 设备型号', '10.222.39.150',
      { rx: 0, tx: 0, burst: 0, idle: true }, { connectedAt: now - (3 * HOUR + 12 * MINUTE), group: '家人', firstSeenAt: now - 12 * DAY }),
    base('00:e0:4c:68:1f:a3', 'DESKTOP-7Q2K', 'WINDOWS', 'Windows', null, 'DHCP 主机名（MSFT 5.0）', '10.222.39.158',
      { rx: 680 * KB, tx: 230 * KB, burst: 3.4 * MB }, { connectedAt: now - 25 * MINUTE, group: '办公', tags: ['台式机'], firstSeenAt: now - 9 * DAY }),
    base('d8:3a:dd:51:0b:7e', 'Pixel 7', 'ANDROID', 'Android', 'Pixel 7', 'DHCP 主机名', '10.222.39.171',
      { rx: 520 * KB, tx: 70 * KB, burst: 2 * MB }, { online: false, lastSeenAt: now - 3 * HOUR - 8 * MINUTE, group: '家人', firstSeenAt: now - 15 * DAY }),
    base('b8:27:eb:9c:33:10', 'raspberrypi', 'LINUX', 'Linux', 'Raspberry Pi 4', 'DHCP 主机名', '10.222.39.120',
      { rx: 90 * KB, tx: 260 * KB, burst: 1.2 * MB }, { online: false, lastSeenAt: now - 2 * DAY - 5 * HOUR, tags: ['NAS'], firstSeenAt: now - 28 * DAY }),
  ]
}

function monthStart(now: number, resetDay: number) {
  const date = new Date(now)
  const start = new Date(date.getFullYear(), date.getMonth(), resetDay)
  if (start.getTime() > now) start.setMonth(start.getMonth() - 1)
  return start.getTime()
}

function createSims(scenario: Scenario): MockSim[] {
  const alerts = scenario === 'alerts'
  return [
    {
      subId: 1,
      slotIndex: 0,
      carrierName: '中国广电',
      displayName: '中国广电',
      generation: 'NR',
      supports5g: true,
      inService: alerts,
      signalDbm: alerts ? -113 : -96,
      isDefaultData: true,
      dataEnabled: true,
      preference: 'PREFER_5G',
      radioDegraded: false,
      weakOn5g: alerts,
      consumedBytes: alerts ? 68.4 * GB : 18.6 * GB,
      limitBytes: 80 * GB,
      quotaEnabled: true,
      breached: false,
      period: 'MONTHLY',
      resetDay: 1,
    },
    {
      subId: 2,
      slotIndex: 1,
      carrierName: '中国联通',
      displayName: '中国联通',
      generation: 'LTE',
      supports5g: true,
      inService: true,
      signalDbm: -104,
      isDefaultData: false,
      dataEnabled: false,
      preference: 'LTE_ONLY',
      radioDegraded: alerts,
      weakOn5g: false,
      consumedBytes: alerts ? 10.6 * GB : 2.3 * GB,
      limitBytes: alerts ? 10 * GB : 0,
      quotaEnabled: alerts,
      breached: alerts,
      period: 'MONTHLY',
      resetDay: 15,
    },
  ]
}

function createWorld(scenario: Scenario): World {
  const now = Date.now()
  const devices = createDevices(now)
  const off = scenario === 'off'
  const alerts = scenario === 'alerts'
  const world: World = {
    scenario,
    serviceStartedAt: now - (2 * HOUR + 3 * MINUTE + 41_000),
    hotspot: {
      enabled: !off,
      busy: false,
      ssid: 'HotspotGate',
      password: 'tidewater88',
      security: 'WPA2',
      band: '5',
      error: alerts ? '上次自动恢复时系统拒绝了热点请求，30 秒后重试成功了' : null,
    },
    access: {
      domain: 'gate.lan',
      domainEnabled: true,
      domainActive: !alerts,
      domainError: alerts ? '拦截规则没装上，稍后自动重试' : null,
      port: 8080,
      authEnabled: scenario === 'auth',
    },
    settings: {
      autoStartOnBoot: true,
      autoEnableHotspot: true,
      keepHotspotAlive: true,
      preciseClientTraffic: false,
      refreshIntervalMs: 2000,
    },
    perClientAvailable: !alerts,
    devices,
    sims: createSims(scenario),
    rates: [],
    totalRx: 0,
    totalTx: 0,
    todayRx: 0,
    todayTx: 0,
    today: new Date(now).toDateString(),
    sessions: new Set(),
    streams: new Set(),
    unreachableUntil: 0,
    timer: null,
    lastTick: now,
  }

  if (off) {
    for (const device of devices) {
      if (device.online) {
        device.online = false
        device.lastSeenAt = now - 22 * MINUTE
      }
    }
  }

  // 用历史曲线同一套公式回填累计值，各处数字才对得上
  const midnight = new Date(new Date(now).toDateString()).getTime()
  const today = sumRange(world, midnight, now)
  world.todayRx = today.rx
  world.todayTx = today.tx
  const session = sumRange(world, now - 2 * HOUR, now)
  world.totalRx = session.rx
  world.totalTx = session.tx
  for (const device of devices) {
    const mine = sumRange(world, Math.max(device.connectedAt, now - DAY), now, device.mac)
    device.sessionRx = device.online ? mine.rx : 0
    device.sessionTx = device.online ? mine.tx : 0
    const life = sumRange(world, now - 3 * DAY, now, device.mac)
    const days = (now - device.firstSeenAt) / DAY
    device.lifetimeRx = (life.rx / 3) * days * 0.8
    device.lifetimeTx = (life.tx / 3) * days * 0.8
  }

  // 预热约 3 分钟的波形
  if (world.hotspot.enabled) {
    const interval = world.settings.refreshIntervalMs
    for (let t = now - 180_000; t <= now; t += interval) {
      stepDevices(world, t)
      world.rates.push(aggregateRates(world, t))
    }
  }
  return world
}

// —— 模拟 ——

function stepDevices(world: World, now: number) {
  for (const device of world.devices) {
    if (!device.online) continue
    const p = device.profile
    if (now >= device.target.until) {
      if (p.idle) {
        device.target = { rx: 200 + Math.random() * 600, tx: 80 + Math.random() * 200, until: now + 4000 + Math.random() * 8000 }
      } else {
        const roll = Math.random()
        const factor =
          roll > 0.94 ? p.burst / Math.max(1, p.rx) : roll < 0.08 ? 0.05 : 0.6 + Math.random() * 0.7
        device.target = {
          rx: p.rx * factor,
          tx: p.tx * (0.7 + Math.random() * 0.6) * Math.min(factor, 2),
          until: now + 6000 + Math.random() * 12000,
        }
      }
    }
    const noise = () => 1 + (Math.random() - 0.5) * 0.12
    device.rxRate = Math.max(0, device.rxRate + (device.target.rx - device.rxRate) * 0.28) * noise()
    device.txRate = Math.max(0, device.txRate + (device.target.tx - device.txRate) * 0.28) * noise()
  }
}

function aggregateRates(world: World, t: number) {
  let rx = 0
  let tx = 0
  for (const device of world.devices) {
    if (!device.online) continue
    rx += device.rxRate
    tx += device.txRate
  }
  return { t, rx: Math.round(rx), tx: Math.round(tx) }
}

function tick(world: World) {
  const now = Date.now()
  const dt = Math.min(10, (now - world.lastTick) / 1000)
  world.lastTick = now

  const today = new Date(now).toDateString()
  if (today !== world.today) {
    world.today = today
    world.todayRx = 0
    world.todayTx = 0
  }

  if (world.hotspot.enabled && !world.hotspot.busy) {
    stepDevices(world, now)
    // 实时速率是「正在用」时的读数，累计值按三成记，开着 dev server 跑一下午数字也不至于离谱
    const share = dt * 0.3
    for (const device of world.devices) {
      if (!device.online) continue
      device.lastSeenAt = now
      device.sessionRx += device.rxRate * share
      device.sessionTx += device.txRate * share
      device.lifetimeRx += device.rxRate * share
      device.lifetimeTx += device.txRate * share
    }
    const point = aggregateRates(world, now)
    world.rates.push(point)
    world.rates = world.rates.filter((item) => item.t >= now - 180_000)
    world.totalRx += point.rx * share
    world.totalTx += point.tx * share
    world.todayRx += point.rx * share
    world.todayTx += point.tx * share

    const dataSim = world.sims.find((sim) => sim.isDefaultData && sim.dataEnabled && !sim.breached)
    if (dataSim) {
      dataSim.consumedBytes += (point.rx + point.tx) * share * 1.04
      if (dataSim.quotaEnabled && dataSim.consumedBytes >= dataSim.limitBytes) {
        dataSim.breached = true
        dataSim.dataEnabled = false
      }
    }
  } else {
    world.rates = []
  }

  for (const sim of world.sims) {
    sim.signalDbm = Math.round(Math.max(-125, Math.min(-75, sim.signalDbm + (Math.random() - 0.5) * 3)))
  }

  broadcast(world)
}

function schedule(world: World) {
  if (world.timer) clearTimeout(world.timer)
  world.timer = setTimeout(() => {
    tick(world)
    schedule(world)
  }, world.settings.refreshIntervalMs)
}

function broadcast(world: World) {
  if (world.streams.size === 0) return
  const frame = `data: ${JSON.stringify(snapshot(world))}\n\n`
  for (const stream of world.streams) stream.write(frame)
}

// —— 序列化成契约（docs/design-system.md 第 10 节） ——

function signalLevel(dbm: number) {
  if (dbm >= -90) return 4
  if (dbm >= -100) return 3
  if (dbm >= -108) return 2
  if (dbm >= -118) return 1
  return 0
}

const SIGNAL_LABELS = ['无信号', '较弱', '一般', '较好', '极好']

function encodeSim(sim: MockSim) {
  // 没注册上网络：没有信号读数，制式未知
  const level = sim.inService ? signalLevel(sim.signalDbm) : 0
  const generation = !sim.inService
    ? 'UNKNOWN'
    : sim.preference === 'LTE_ONLY' || !sim.supports5g
      ? sim.generation === 'NR'
        ? 'LTE'
        : sim.generation
      : sim.generation
  const ratio = sim.quotaEnabled && sim.limitBytes > 0 ? sim.consumedBytes / sim.limitBytes : 0
  const periodStartAt = monthStart(Date.now(), sim.resetDay)
  const end = new Date(periodStartAt)
  end.setMonth(end.getMonth() + 1)
  return {
    subId: sim.subId,
    slotIndex: sim.slotIndex,
    carrierName: sim.carrierName,
    displayName: sim.displayName,
    generation,
    generationLabel: { NR: '5G', LTE: '4G', WCDMA: '3G', GSM: '2G', UNKNOWN: '—' }[generation],
    signalLevel: level,
    signalDbm: sim.inService ? sim.signalDbm : null,
    signalLabel: SIGNAL_LABELS[level],
    inService: sim.inService,
    isDefaultData: sim.isDefaultData,
    dataEnabled: sim.dataEnabled,
    preference: sim.preference,
    preferenceLabel: sim.preference === 'PREFER_5G' ? '5G 优先' : '仅 4G',
    radioDegraded: sim.radioDegraded,
    radioSummary: sim.radioDegraded ? '4G' : sim.preference === 'LTE_ONLY' ? '2G/3G/4G' : '2G/3G/4G/5G',
    weakOn5g: sim.weakOn5g && generation === 'NR',
    consumedBytes: Math.round(sim.consumedBytes),
    limitBytes: sim.limitBytes,
    remainingBytes: Math.max(0, Math.round(sim.limitBytes - sim.consumedBytes)),
    usedRatio: ratio,
    quotaEnabled: sim.quotaEnabled,
    breached: sim.breached,
    periodStartAt: sim.period === 'MANUAL' ? periodStartAt - 9 * DAY : periodStartAt,
    periodEndAt: sim.period === 'MANUAL' ? 0 : end.getTime(),
    period: sim.period,
    resetDay: sim.resetDay,
  }
}

function deviceName(device: MockDevice) {
  return device.nickname ?? device.detectedName
}

function snapshot(world: World) {
  const now = Date.now()
  const online = world.hotspot.enabled ? world.devices.filter((device) => device.online) : []
  const { hotspot, access } = world
  const enabled = hotspot.enabled
  return {
    hotspot: {
      enabled,
      busy: hotspot.busy,
      ssid: hotspot.ssid,
      security: SECURITY_LABELS[hotspot.security],
      securityValue: hotspot.security,
      band: BAND_LABELS[hotspot.band],
      bandValue: hotspot.band,
      gatewayIp: enabled ? GATEWAY : null,
      interface: enabled ? 'wlan2' : null,
      webUrl: enabled ? `http://${GATEWAY}:${access.port}` : null,
      domainUrl: enabled && access.domainEnabled && access.domainActive ? `http://${access.domain}:${access.port}` : null,
      clientCount: online.length,
      rootAvailable: true,
      uptimeMs: now - world.serviceStartedAt,
      error: hotspot.error,
    },
    access: { ...access },
    traffic: {
      totalRx: Math.round(world.totalRx),
      totalTx: Math.round(world.totalTx),
      rxRate: world.rates.at(-1)?.rx ?? 0,
      txRate: world.rates.at(-1)?.tx ?? 0,
      todayRx: Math.round(world.todayRx),
      todayTx: Math.round(world.todayTx),
      perClientAvailable: world.perClientAvailable,
      capturedAt: now,
    },
    rates: world.rates,
    clients: online.map((device) => ({
      id: device.mac,
      name: deviceName(device),
      ip: device.ip,
      mac: device.mac,
      connectedMillis: now - device.connectedAt,
      firstSeenAt: device.firstSeenAt,
      lastSeenAt: now,
      rxBytes: Math.round(device.sessionRx),
      txBytes: Math.round(device.sessionTx),
      rxRate: Math.round(device.rxRate),
      txRate: Math.round(device.txRate),
      lifetimeRxBytes: Math.round(device.lifetimeRx),
      lifetimeTxBytes: Math.round(device.lifetimeTx),
      trafficAvailable: world.perClientAvailable,
      online: true,
      kind: device.kind,
      kindLabel: device.kindLabel,
      kindEvidence: device.evidence,
      model: device.model,
      group: device.group,
      tags: device.tags,
    })),
    sims: world.sims.map(encodeSim),
    settings: { ...world.settings },
    server: { port: access.port, refreshIntervalMs: world.settings.refreshIntervalMs, version: '2.0.0' },
  }
}

// —— 操作 ——

function reconnectDevices(world: World, delayMs: number) {
  setTimeout(() => {
    const now = Date.now()
    world.hotspot.busy = false
    for (const device of world.devices) {
      // 只把「本来就常连」的四台接回来，离线的两台继续离线
      if (['3c:22:fb:8a:41:0e', 'a4:83:e7:2c:91:5d', 'f0:2f:4b:13:7a:c2', '00:e0:4c:68:1f:a3'].includes(device.mac)) {
        device.online = true
        device.connectedAt = now
        device.sessionRx = 0
        device.sessionTx = 0
      }
    }
    world.rates = []
    world.totalRx = 0
    world.totalTx = 0
  }, delayMs)
}

/** 模拟「热点重开」：这期间页面所在的设备也会掉线。 */
function restartHotspot(world: World) {
  world.hotspot.busy = true
  world.unreachableUntil = Date.now() + 3500
  for (const stream of world.streams) stream.destroy()
  world.streams.clear()
  reconnectDevices(world, 3000)
}

function validateDomain(raw: string): string | null {
  const domain = raw.trim().toLowerCase().replace(/\.$/, '')
  const labels = domain.split('.')
  if (labels.length < 2) return '域名至少要两段，比如 gate.lan'
  if (labels.some((label) => !/^[a-z0-9-]+$/.test(label))) return '域名只能用字母、数字和连字符'
  if (domain.endsWith('.local')) return '.local 留给 mDNS 用了，换个后缀'
  return null
}

// —— HTTP ——

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

function send(res: ServerResponse, status: number, body: unknown, headers: Record<string, string> = {}) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    ...headers,
  })
  res.end(JSON.stringify(body))
}

const ok = (res: ServerResponse, headers?: Record<string, string>) => send(res, 200, { ok: true }, headers)
const fail = (res: ServerResponse, status: number, error: string) => send(res, status, { ok: false, error })

async function readBody(req: IncomingMessage): Promise<Record<string, unknown>> {
  const chunks: Buffer[] = []
  for await (const chunk of req) chunks.push(chunk as Buffer)
  if (chunks.length === 0) return {}
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8')) as Record<string, unknown>
  } catch {
    return {}
  }
}

function scenarioOf(req: IncomingMessage): Scenario {
  try {
    const value = new URL(req.headers.referer ?? '').searchParams.get('mock')
    return SCENARIOS.includes(value as Scenario) ? (value as Scenario) : 'default'
  } catch {
    return 'default'
  }
}

function cookie(req: IncomingMessage, name: string) {
  return (req.headers.cookie ?? '')
    .split(';')
    .map((part) => part.trim())
    .find((part) => part.startsWith(`${name}=`))
    ?.slice(name.length + 1)
}

/** 简单的二维码样子的图（不是真二维码，扫不出东西），开发时看排版用。 */
function fakeQr(seed: string) {
  const size = 29
  const dark = (x: number, y: number) => {
    const finder = (fx: number, fy: number) => {
      const dx = x - fx
      const dy = y - fy
      if (dx < 0 || dy < 0 || dx > 6 || dy > 6) return null
      return dx === 0 || dy === 0 || dx === 6 || dy === 6 || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4)
    }
    const f = finder(0, 0) ?? finder(size - 7, 0) ?? finder(0, size - 7)
    if (f !== null) return f
    if ((x === 7 || y === 7) && (x < 8 || y < 8)) return false
    if (x === size - 8 && y < 8) return false
    if (y === size - 8 && x < 8) return false
    if (x === 6 || y === 6) return (x + y) % 2 === 0
    return hash(`${seed}|${x}|${y}`) > 0.52
  }
  let path = ''
  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) if (dark(x, y)) path += `M${x} ${y}h1v1h-1z`
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="-2 -2 ${size + 4} ${size + 4}" shape-rendering="crispEdges"><rect x="-2" y="-2" width="${size + 4}" height="${size + 4}" fill="#fff"/><path d="${path}" fill="#0E1726"/></svg>`
}

export function mockApi(): Plugin {
  const worlds = new Map<Scenario, World>()
  const world = (scenario: Scenario) => {
    let value = worlds.get(scenario)
    if (!value) {
      value = createWorld(scenario)
      worlds.set(scenario, value)
      schedule(value)
    }
    return value
  }

  return {
    name: 'hotspotgate-mock-api',
    apply: 'serve',
    configureServer(server) {
      server.httpServer?.once('close', () => {
        for (const item of worlds.values()) if (item.timer) clearTimeout(item.timer)
      })
      server.config.logger.info('\n  HotspotGate mock API 已启用（设置 HOTSPOT_DEV_TARGET=http://<网关>:8080 可改连真机）\n')

      server.middlewares.use(async (req, res, next) => {
        const url = new URL(req.url ?? '/', 'http://localhost')
        if (!url.pathname.startsWith('/api/')) return next()
        const w = world(scenarioOf(req))
        const path = url.pathname
        const method = req.method ?? 'GET'

        try {
          // 热点重启期间：这台设备也掉线了，连接直接断开
          if (Date.now() < w.unreachableUntil) {
            await sleep(400)
            req.socket.destroy()
            return
          }

          // —— 登录 ——
          if (path === '/api/auth/session') return send(res, 200, { required: w.access.authEnabled })
          if (path === '/api/auth/login') {
            await sleep(450)
            const body = await readBody(req)
            if (body.username === 'admin' && body.password === '12345678') {
              const token = randomBytes(12).toString('hex')
              w.sessions.add(token)
              return ok(res, { 'Set-Cookie': `hg_session=${token}; Path=/; HttpOnly; SameSite=Strict` })
            }
            return fail(res, 401, '用户名或密码不对')
          }
          if (path === '/api/auth/logout') {
            const token = cookie(req, 'hg_session')
            if (token) w.sessions.delete(token)
            return ok(res, { 'Set-Cookie': 'hg_session=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0' })
          }
          if (w.access.authEnabled && !w.sessions.has(cookie(req, 'hg_session') ?? '')) {
            return fail(res, 401, '需要登录')
          }

          // —— 读 ——
          if (method === 'GET') {
            if (path === '/api/state') return send(res, 200, snapshot(w))
            if (path === '/api/stream') {
              res.writeHead(200, {
                'Content-Type': 'text/event-stream',
                'Cache-Control': 'no-cache',
                Connection: 'keep-alive',
                'X-Accel-Buffering': 'no',
              })
              res.write('retry: 2000\n\n')
              res.write(`data: ${JSON.stringify(snapshot(w))}\n\n`)
              w.streams.add(res)
              req.on('close', () => w.streams.delete(res))
              return
            }
            if (path === '/api/qr.png') {
              res.writeHead(200, { 'Content-Type': 'image/svg+xml', 'Cache-Control': 'no-store' })
              return res.end(fakeQr(`${w.hotspot.ssid}|${w.hotspot.security}`))
            }
            if (path === '/api/devices') {
              await sleep(120)
              const now = Date.now()
              const devices = w.devices
                .map((device) => {
                  const online = device.online && w.hotspot.enabled
                  return {
                    mac: device.mac,
                    name: deviceName(device),
                    kind: device.kind,
                    kindLabel: device.kindLabel,
                    model: device.model,
                    group: device.group,
                    tags: device.tags,
                    lastIp: device.ip,
                    firstSeenAt: device.firstSeenAt,
                    lastSeenAt: online ? now : device.lastSeenAt,
                    online,
                    lifetimeRxBytes: Math.round(device.lifetimeRx),
                    lifetimeTxBytes: Math.round(device.lifetimeTx),
                  }
                })
                .sort((a, b) => b.lastSeenAt - a.lastSeenAt)
              return send(res, 200, { devices })
            }
            const reservationMatch = path.match(/^\/api\/devices\/([^/]+)\/reservation$/)
            if (reservationMatch) {
              const mac = decodeURIComponent(reservationMatch[1]).toLowerCase()
              const device = w.devices.find((item) => item.mac === mac)
              if (!device) return fail(res, 404, '找不到这台设备')
              return send(res, 200, { available: true, hookLoaded: true, ip: device.reservationIp ?? null, manual: Boolean(device.reservationIp) })
            }
            const ranges: Record<string, number> = { '1h': HOUR, '6h': 6 * HOUR, '24h': DAY, '7d': 7 * DAY, '30d': 30 * DAY }
            if (path === '/api/traffic/history') {
              await sleep(90 + Math.random() * 120)
              const rangeMs = ranges[url.searchParams.get('range') ?? '1h'] ?? HOUR
              return send(res, 200, series(w, rangeMs, url.searchParams.get('mac')))
            }
            if (path === '/api/traffic/usage') {
              await sleep(90 + Math.random() * 120)
              const rangeMs = ranges[url.searchParams.get('range') ?? '1h'] ?? HOUR
              const devices = w.devices
                .map((device) => {
                  const { points } = series(w, rangeMs, device.mac)
                  const rx = points.reduce((sum, point) => sum + point.rx, 0)
                  const tx = points.reduce((sum, point) => sum + point.tx, 0)
                  return { mac: device.mac, name: deviceName(device), kind: device.kind, rx, tx, total: rx + tx }
                })
                .filter((item) => item.total > 0)
                .sort((a, b) => b.total - a.total)
              return send(res, 200, { devices })
            }
            return fail(res, 404, '未知接口')
          }

          // —— 写 ——
          if (method !== 'POST') return fail(res, 405, '必须使用 POST')
          const body = await readBody(req)
          const confirmed = url.searchParams.get('confirm') === 'yes'
          await sleep(280 + Math.random() * 420)
          if (w.scenario === 'flaky' && Math.random() < 0.5) return fail(res, 500, '手机没响应，过一会儿再试')

          if (path === '/api/hotspot/enable') {
            w.hotspot.busy = true
            setTimeout(() => {
              w.hotspot.enabled = true
              reconnectDevices(w, 1500)
            }, 1200)
            return ok(res)
          }
          if (path === '/api/hotspot/disable') {
            if (!confirmed) return fail(res, 400, '关闭热点需要确认')
            w.hotspot.busy = true
            setTimeout(() => {
              const now = Date.now()
              w.hotspot.enabled = false
              w.hotspot.busy = false
              w.rates = []
              for (const device of w.devices) {
                if (device.online) device.lastSeenAt = now
              }
            }, 1200)
            return ok(res)
          }
          if (path === '/api/hotspot/restart') {
            if (!confirmed) return fail(res, 400, '重启热点需要确认')
            setTimeout(() => restartHotspot(w), 300)
            return ok(res)
          }
          if (path === '/api/hotspot/config') {
            const ssid = typeof body.ssid === 'string' ? body.ssid.trim() : w.hotspot.ssid
            const password = typeof body.password === 'string' && body.password ? body.password : w.hotspot.password
            const security = (typeof body.security === 'string' ? body.security : w.hotspot.security) as World['hotspot']['security']
            const band = (typeof body.band === 'string' ? body.band : w.hotspot.band) as World['hotspot']['band']
            if (!ssid) return fail(res, 400, '网络名称不能为空')
            if (Buffer.byteLength(ssid) > 32) return fail(res, 400, '网络名称太长了')
            if (security !== 'OPEN' && (password.length < 8 || password.length > 63)) return fail(res, 400, '密码要 8 到 63 位')
            if (!(security in SECURITY_LABELS)) return fail(res, 400, `未知加密方式 ${security}`)
            if (!(band in BAND_LABELS)) return fail(res, 400, `未知频段 ${band}`)
            const changed = ssid !== w.hotspot.ssid || password !== w.hotspot.password || security !== w.hotspot.security || band !== w.hotspot.band
            const restart = changed && w.hotspot.enabled
            if (restart && !confirmed) return fail(res, 400, '这些改动需要重开热点，所有设备会断开重连，请确认')
            Object.assign(w.hotspot, { ssid, password, security, band })
            if (restart) setTimeout(() => restartHotspot(w), 300)
            return ok(res)
          }
          if (path === '/api/settings') {
            const keys = ['autoStartOnBoot', 'autoEnableHotspot', 'keepHotspotAlive', 'preciseClientTraffic', 'refreshIntervalMs'] as const
            for (const key of keys) {
              if (!(key in body)) continue
              if (key === 'refreshIntervalMs') {
                const value = Number(body[key])
                if (!Number.isFinite(value) || value < 500 || value > 10_000) return fail(res, 400, '刷新间隔不合法')
                w.settings.refreshIntervalMs = value
                schedule(w)
              } else {
                w.settings[key] = Boolean(body[key])
              }
            }
            if (w.settings.preciseClientTraffic) w.perClientAvailable = true
            return ok(res)
          }
          if (path === '/api/access/domain') {
            if (typeof body.domain === 'string') {
              const error = validateDomain(body.domain)
              if (error) return fail(res, 400, error)
              w.access.domain = body.domain.trim().toLowerCase().replace(/\.$/, '')
            }
            if (typeof body.enabled === 'boolean') w.access.domainEnabled = body.enabled
            w.access.domainActive = false
            w.access.domainError = null
            setTimeout(() => {
              if (w.scenario === 'alerts') w.access.domainError = '53 端口被别的应用占着，固定域名暂时用不了'
              else w.access.domainActive = true
            }, 2500)
            return ok(res)
          }

          const reservationMatch = path.match(/^\/api\/devices\/([^/]+)\/reservation$/)
          if (reservationMatch) {
            const mac = decodeURIComponent(reservationMatch[1]).toLowerCase()
            const device = w.devices.find((item) => item.mac === mac)
            if (!device) return fail(res, 404, '找不到这台设备')
            if (body.ip === null) device.reservationIp = null
            else if (typeof body.ip === 'string' && body.ip.trim()) device.reservationIp = body.ip.trim()
            else return fail(res, 400, 'IPv4 地址不能为空')
            return ok(res)
          }
          const deviceMatch = path.match(/^\/api\/devices\/([^/]+)\/(rename|tags|group|forget)$/)
          if (deviceMatch) {
            const mac = decodeURIComponent(deviceMatch[1]).toLowerCase()
            const device = w.devices.find((item) => item.mac === mac)
            if (!device) return fail(res, 404, '找不到这台设备')
            switch (deviceMatch[2]) {
              case 'rename': {
                const name = typeof body.nickname === 'string' ? body.nickname.trim() : ''
                device.nickname = name || null
                return ok(res)
              }
              case 'tags':
                device.tags = Array.isArray(body.tags) ? body.tags.filter((tag): tag is string => typeof tag === 'string' && tag.trim() !== '') : []
                return ok(res)
              case 'group': {
                const group = typeof body.group === 'string' ? body.group.trim() : ''
                device.group = group || null
                return ok(res)
              }
              case 'forget':
                if (device.online && w.hotspot.enabled) return fail(res, 400, '这台设备还在线，断开之后才能忘记')
                w.devices = w.devices.filter((item) => item !== device)
                return ok(res)
            }
          }

          const simMatch = path.match(/^\/api\/sim\/(\d+)\/([a-z-]+)$/)
          if (simMatch) {
            const sim = w.sims.find((item) => item.subId === Number(simMatch[1]))
            if (!sim) return fail(res, 404, '找不到这张卡')
            const action = simMatch[2]
            const needsConfirm = ['data', 'preference', 'default-data', 'restore'].includes(action)
            if (needsConfirm && !confirmed) return fail(res, 400, '该操作会改变联网状态，需要确认')
            switch (action) {
              case 'data':
                sim.dataEnabled = Boolean(body.enabled)
                return ok(res)
              case 'preference':
                if (body.preference !== 'PREFER_5G' && body.preference !== 'LTE_ONLY') return fail(res, 400, '未知的网络偏好')
                sim.preference = body.preference
                sim.radioDegraded = false
                sim.weakOn5g = false
                sim.generation = body.preference === 'PREFER_5G' && sim.supports5g ? 'NR' : 'LTE'
                return ok(res)
              case 'default-data':
                for (const other of w.sims) {
                  other.isDefaultData = other === sim
                  if (other !== sim) other.dataEnabled = false
                }
                sim.dataEnabled = !sim.breached
                return ok(res)
              case 'restore':
                sim.breached = false
                sim.dataEnabled = true
                return ok(res)
              case 'quota':
                if (typeof body.enabled === 'boolean') sim.quotaEnabled = body.enabled
                if (typeof body.limitBytes === 'number' && body.limitBytes > 0) sim.limitBytes = body.limitBytes
                if (body.period === 'MONTHLY' || body.period === 'ROLLING_30D' || body.period === 'MANUAL') sim.period = body.period
                if (typeof body.resetDay === 'number') sim.resetDay = Math.min(28, Math.max(1, body.resetDay))
                sim.breached = sim.quotaEnabled && sim.consumedBytes >= sim.limitBytes
                if (sim.breached) sim.dataEnabled = false
                return ok(res)
              case 'usage': {
                const bytes = Number(body.bytes)
                if (!Number.isFinite(bytes) || bytes < 0) return fail(res, 400, 'bytes 不合法')
                sim.consumedBytes = bytes
                if (sim.breached && (!sim.quotaEnabled || bytes < sim.limitBytes)) {
                  sim.breached = false
                  sim.dataEnabled = true
                }
                return ok(res)
              }
            }
            return fail(res, 404, '未知操作')
          }

          return fail(res, 404, '未知接口')
        } catch (error) {
          server.config.logger.error(`mock api 出错：${String(error)}`)
          if (!res.headersSent) fail(res, 500, '服务器内部错误')
        } finally {
          // 写操作之后立刻推一帧，页面上马上能看到变化
          if (method === 'POST' && path !== '/api/auth/login' && path !== '/api/auth/logout') {
            setTimeout(() => broadcast(w), 50)
          }
        }
      })
    },
  }
}
