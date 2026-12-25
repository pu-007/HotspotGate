import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { ArrowDown, ArrowUp, Check, Copy, Pencil, Plus, Trash2, X } from 'lucide-react'

import { useGate, useMinuteNow } from '@/app/gate'
import { UsageBars } from '@/components/charts'
import { DeviceAvatar } from '@/components/DeviceIcon'
import { RollingNumber } from '@/components/RollingNumber'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useConfirm } from '@/components/ui/dialog'
import { Badge, StatusDot } from '@/components/ui/feedback'
import { Sheet } from '@/components/ui/sheet'
import { useToast } from '@/components/ui/toast'
import { invalidate, useCachedFetch } from '@/hooks/useCachedFetch'
import {
  fetchDhcpReservation,
  fetchDevices,
  fetchHistory,
  forgetDevice,
  renameDevice,
  setDeviceGroup,
  setDhcpReservation,
  setDeviceTags,
  type DhcpReservation,
  UnauthorizedError,
} from '@/lib/api'
import { copyText } from '@/lib/clipboard'
import { fromClient, fromRecord, isIdle, totalRate, type DeviceView } from '@/lib/devices'
import { formatBytes, formatDateTime, formatDuration, formatRate, formatRelative } from '@/lib/format'
import { rebucketWith } from '@/lib/series'
import { cn } from '@/lib/utils'

const MAX_TAGS = 8
const MAX_TAG_LENGTH = 12

/**
 * 设备详情抽屉：大头像 + 可直接改的名字 → 实时速率、本次 / 累计流量 → 最近 24 小时用量
 * → IP、MAC、识别依据 → 标签、分组。每一项改完即保存，没有底部的大「保存」按钮。
 */
export function DeviceSheet({ deviceKey, onClose }: { deviceKey: string | null; onClose: () => void }) {
  const { state } = useGate()
  const { data: records } = useCachedFetch('devices', fetchDevices, { refreshMs: 30_000 })

  const found = useMemo(() => {
    if (!deviceKey) return null
    const key = deviceKey.toLowerCase()
    const record = records?.find((item) => item.mac.toLowerCase() === key)
    const client = state?.clients.find((item) => (item.mac ?? item.id).toLowerCase() === key)
    if (client) return fromClient(client, record)
    if (record) return fromRecord(record)
    return null
  }, [deviceKey, records, state])

  // 关闭动画期间 deviceKey 已经是 null 了，内容得留着，不然抽屉滑出去的时候是空的
  const lastShown = useRef<DeviceView | null>(null)
  if (found) lastShown.current = found
  const device = found ?? lastShown.current
  const open = Boolean(deviceKey) && Boolean(device)

  // 打开了却找不到（被忘记了 / 链接失效）就直接关掉
  useEffect(() => {
    if (deviceKey && !found && records) onClose()
  }, [deviceKey, found, records, onClose])

  const groups = useMemo(() => {
    const set = new Set<string>()
    state?.clients.forEach((client) => client.group && set.add(client.group))
    records?.forEach((record) => record.group && set.add(record.group))
    return [...set].sort((a, b) => a.localeCompare(b, 'zh-Hans-CN'))
  }, [state, records])

  return (
    <Sheet
      open={open}
      onOpenChange={(next) => !next && onClose()}
      title={device ? `${device.name} 的详情` : '设备详情'}
    >
      {device && <DeviceDetail key={device.key} device={device} groups={groups} onForgotten={onClose} />}
    </Sheet>
  )
}

function DeviceDetail({
  device,
  groups,
  onForgotten,
}: {
  device: DeviceView
  groups: string[]
  onForgotten: () => void
}) {
  const { state, serverNow, refresh } = useGate()
  const now = useMinuteNow(serverNow)
  const toast = useToast()
  const confirm = useConfirm()
  const perClient = state?.traffic.perClientAvailable ?? true
  const [reservationState, setReservationState] = useState<DhcpReservation | null>(null)
  const [reservationIp, setReservationIp] = useState('')
  const [reservationBusy, setReservationBusy] = useState(false)
  useEffect(() => {
    if (!device.mac) return
    let active = true
    setReservationState(null)
    fetchDhcpReservation(device.mac).then((result) => {
      if (!active) return
      setReservationState(result)
      setReservationIp(result.ip ?? device.ip ?? '')
    }).catch((error: unknown) => {
      if (!active) return
      setReservationState({ available: false, hookLoaded: false, ip: null, manual: false, error: error instanceof Error ? error.message : undefined })
    })
    return () => { active = false }
  }, [device.mac, device.ip])

  /** 保存后立刻回显：拉一次状态 + 让设备档案重拉 */
  const afterSave = async () => {
    invalidate('devices')
    await refresh(true)
  }

  const fail = (e: unknown, fallback: string) => {
    if (e instanceof UnauthorizedError) return
    toast(e instanceof Error ? e.message : fallback, { tone: 'error' })
  }
  const refreshReservation = async () => {
    if (!device.mac) return
    const result = await fetchDhcpReservation(device.mac)
    setReservationState(result)
    setReservationIp(result.ip ?? device.ip ?? '')
  }
  const saveReservation = async (ip: string | null) => {
    if (!device.mac) return
    setReservationBusy(true)
    try {
      await setDhcpReservation(device.mac, ip)
      await refreshReservation()
      toast(ip ? '已保存地址保留 ' + ip : '已取消固定 IP')
    } catch (error) {
      fail(error, 'DHCP 地址保留保存失败')
    } finally {
      setReservationBusy(false)
    }
  }

  const forget = () =>
    confirm({
      title: `忘记「${device.name}」？`,
      description: '它的名字、标签和分组都会清掉，下次连上会当成一台新设备。',
      confirmLabel: '忘记设备',
      tone: 'danger',
      action: async () => {
        await forgetDevice(device.mac!)
        toast(`已忘记「${device.name}」`)
        onForgotten()
        invalidate('devices')
      },
    })

  return (
    <div className="pb-[max(24px,env(safe-area-inset-bottom))]">
      {/* 头部 */}
      <div className="flex items-start gap-4 px-6 pr-14 pt-6 max-sm:pt-3">
        <DeviceAvatar kind={device.kind} size="lg" offline={!device.online} />
        <div className="min-w-0 flex-1 pt-0.5">
          <NameEditor
            device={device}
            onSaved={afterSave}
            onError={(e) => fail(e, '改名没成功')}
          />
          <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-callout text-text-3">
            {device.online ? (
              <span className="inline-flex items-center gap-1.5 font-medium text-success-text">
                <StatusDot tone="live" className="size-1.5" />
                在线
              </span>
            ) : (
              <span className="inline-flex items-center gap-1.5">
                <StatusDot tone="idle" className="size-1.5" />
                {formatRelative(device.lastSeenAt, now)}在线
              </span>
            )}
            <span className="text-text-4">·</span>
            <span className="truncate">{[device.kindLabel, device.model].filter(Boolean).join(' · ')}</span>
          </p>
        </div>
      </div>

      {/* 读数 */}
      <div className="mx-6 mt-6 overflow-hidden rounded-[14px] border bg-sunken/50">
        <div className="px-4 py-3.5">
          <p className="text-caption text-text-3">实时速率</p>
          {device.online && device.trafficAvailable ? (
            <>
              <p className={cn('mt-1 text-metric', isIdle(device) ? 'text-text-3' : 'text-accent')}>
                {isIdle(device) ? (
                  '空闲'
                ) : (
                  <RollingNumber
                    value={totalRate(device)}
                    format={formatRate}
                    unitClassName="ml-1 text-[15px] font-medium text-accent/80"
                  />
                )}
              </p>
              <p className="mt-0.5 flex items-center gap-3 text-caption tabular-nums text-text-3">
                <span className="inline-flex items-center gap-1">
                  <ArrowDown className="size-3" />
                  {formatRate(device.rxRate)}
                </span>
                <span className="inline-flex items-center gap-1">
                  <ArrowUp className="size-3" />
                  {formatRate(device.txRate)}
                </span>
              </p>
            </>
          ) : (
            <p className="mt-1 text-metric text-text-4">{device.online ? '暂不可用' : '离线'}</p>
          )}
        </div>
        <div className="grid grid-cols-2 border-t">
          <MiniStat
            label="本次流量"
            value={device.sessionBytes !== null ? formatBytes(device.sessionBytes) : '—'}
            hint={device.online ? `已连 ${formatDuration(device.connectedMillis)}` : '本次未连接'}
          />
          <MiniStat
            label="累计流量"
            value={formatBytes(device.lifetimeBytes)}
            hint={device.firstSeenAt ? `自 ${formatDateTime(device.firstSeenAt, now)}` : '历史合计'}
            className="border-l"
          />
        </div>
      </div>

      {/* 最近 24 小时 */}
      <Section title="最近 24 小时">
        {device.mac && perClient ? (
          <DayUsage mac={device.mac} />
        ) : (
          <p className="rounded-block bg-sunken/60 px-3 py-3 text-callout text-text-3">
            {device.mac ? '分设备流量暂时不可用，打开「精确分设备流量」后才有这张图' : '读不到这台设备的 MAC，没法单独统计'}
          </p>
        )}
      </Section>

      {/* 详细信息 */}
      <Section title="详细信息">
        <dl className="divide-y overflow-hidden rounded-[14px] border">
          <InfoRow label={device.online ? 'IP 地址' : '上次 IP'} value={device.ip ?? '—'} mono />
          <InfoRow
            label="MAC 地址"
            value={device.mac ?? '读不到'}
            mono={Boolean(device.mac)}
            copy={device.mac ?? undefined}
          />
          <InfoRow label="识别依据" value={device.evidence ?? (device.online ? '—' : '离线时不可用')} />
          <InfoRow label="首次出现" value={device.firstSeenAt ? formatDateTime(device.firstSeenAt, now) : '—'} />
          <InfoRow
            label="最近在线"
            value={device.online ? '现在' : device.lastSeenAt ? formatDateTime(device.lastSeenAt, now) : '—'}
          />
        </dl>
      </Section>

      {device.mac && (
        <Section title="DHCP 地址保留">
          {reservationState === null ? (
            <p className="text-callout text-text-3">正在读取地址保留状态…</p>
          ) : !reservationState.available ? (
            <p className="rounded-block bg-sunken/60 px-3 py-3 text-callout text-text-3">
              安装并启用 HotspotGate DHCP 保留 Vector 模块后，可固定此设备的地址。
            </p>
          ) : (
            <div className="space-y-3">
              <p className="text-callout text-text-3">
                {reservationState.ip
                  ? (reservationState.manual ? '手动保留 ' : '自动保留 ') + reservationState.ip + '。'
                  : '尚未保留地址。'}
                {!reservationState.hookLoaded
                  ? '模块尚未连接热点，设置可先保存。'
                  : reservationState.activeIp ? '当前租约 ' + reservationState.activeIp + '。' : '暂未检测到有效租约。'}
              </p>
              <label htmlFor="device-reservation-ip" className="block text-[13px] font-medium text-text-2">固定 IPv4 地址</label>
              <Input
                id="device-reservation-ip"
                inputMode="decimal"
                autoComplete="off"
                spellCheck={false}
                value={reservationIp}
                onChange={(event) => setReservationIp(event.target.value)}
                placeholder={device.ip ?? '192.168.104.128'}
                aria-label="固定 IPv4 地址"
              />
              <p className="text-caption text-text-3">热点网段 192.168.104.0/24，网关 192.168.104.95 不可用</p>
              <div className="flex flex-wrap gap-2">
                <Button variant="primary" loading={reservationBusy} disabled={!reservationIp.trim() && !device.ip}
                  onClick={() => void saveReservation(reservationIp.trim() || device.ip || null)}>
                  保存固定 IP
                </Button>
                {reservationState.ip && <Button loading={reservationBusy} onClick={() => void saveReservation(null)}>取消固定</Button>}
              </div>
            </div>
          )}
        </Section>
      )}
      {device.mac ? (
        <>
          <Section title="标签" hint={`回车添加，最多 ${MAX_TAGS} 个`}>
            <TagsEditor
              mac={device.mac}
              tags={device.tags}
              onSaved={afterSave}
              onError={(e) => fail(e, '标签没保存上')}
            />
          </Section>
          <Section title="分组">
            <GroupPicker
              mac={device.mac}
              value={device.group}
              groups={groups}
              onSaved={afterSave}
              onError={(e) => fail(e, '分组没保存上')}
            />
          </Section>
        </>
      ) : (
        <Section title="编辑">
          <p className="rounded-block bg-sunken/60 px-3 py-3 text-callout text-text-3">
            读不到这台设备的 MAC，暂时没法改名、打标签和分组
          </p>
        </Section>
      )}

      {!device.online && device.mac && (
        <div className="mx-6 mt-8 border-t pt-6">
          <Button variant="danger-soft" size="lg" icon={<Trash2 />} className="w-full" onClick={() => void forget()}>
            忘记此设备
          </Button>
          <p className="mt-2 text-center text-caption text-text-3">只会删掉档案，不影响它下次连接</p>
        </div>
      )}
    </div>
  )
}

function Section({ title, hint, children }: { title: string; hint?: string; children: ReactNode }) {
  return (
    <section className="mx-6 mt-7">
      <div className="mb-2.5 flex items-baseline justify-between gap-3">
        <h3 className="text-[13px] font-semibold text-text">{title}</h3>
        {hint && <span className="text-caption text-text-4">{hint}</span>}
      </div>
      {children}
    </section>
  )
}

function MiniStat({
  label,
  value,
  hint,
  className,
}: {
  label: string
  value: string
  hint: string
  className?: string
}) {
  return (
    <div className={cn('min-w-0 px-4 py-3', className)}>
      <p className="text-caption text-text-3">{label}</p>
      <p className="mt-1 truncate text-[17px] font-semibold tabular-nums text-text">{value}</p>
      <p className="mt-0.5 truncate text-caption text-text-4">{hint}</p>
    </div>
  )
}

function InfoRow({
  label,
  value,
  mono,
  copy,
}: {
  label: string
  value: string
  mono?: boolean
  copy?: string
}) {
  const toast = useToast()
  return (
    <div className="flex min-h-11 items-center gap-4 px-3.5 py-2">
      <dt className="w-[72px] shrink-0 text-callout text-text-3">{label}</dt>
      <dd
        className={cn(
          'min-w-0 flex-1 truncate text-right text-[13px] text-text',
          mono && 'font-mono tracking-tight',
        )}
        title={value}
      >
        {value}
      </dd>
      {copy && (
        <button
          type="button"
          onClick={async () => {
            const ok = await copyText(copy)
            toast(ok ? '已复制' : '复制没成功', { tone: ok ? 'success' : 'error' })
          }}
          className="-mr-1.5 flex size-7 shrink-0 items-center justify-center rounded-[7px] text-text-3 transition-colors hover:bg-hover hover:text-text"
          aria-label={`复制${label}`}
        >
          <Copy className="size-3.5" />
        </button>
      )}
    </div>
  )
}

function DayUsage({ mac }: { mac: string }) {
  const { serverNow } = useGate()
  const { data } = useCachedFetch(
    `history:24h:${mac}`,
    (signal) => fetchHistory('24h', mac, signal),
    { refreshMs: 60_000 },
  )
  const points = useMemo(
    () => (data ? rebucketWith(data, 24 * 3_600_000, 3_600_000, serverNow()) : []),
    [data, serverNow],
  )
  const total = points.reduce((sum, point) => sum + point.total, 0)

  return (
    <div className="rounded-[14px] border px-4 pb-3 pt-4">
      <p className="mb-4 text-caption text-text-3">
        共 <span className="font-semibold tabular-nums text-text">{data ? formatBytes(total) : '—'}</span>
      </p>
      <UsageBars points={points} />
    </div>
  )
}

/** 名字：点一下就地变输入框，回车或失焦保存，Esc 放弃。留空恢复自动识别的名字。 */
function NameEditor({
  device,
  onSaved,
  onError,
}: {
  device: DeviceView
  onSaved: () => Promise<void>
  onError: (e: unknown) => void
}) {
  const toast = useToast()
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState(device.name)
  const [saving, setSaving] = useState(false)
  const [optimistic, setOptimistic] = useState<string | null>(null)
  const cancelled = useRef(false)

  // 服务端回显到了就丢掉乐观值
  useEffect(() => setOptimistic(null), [device.name])

  const canEdit = Boolean(device.mac)
  const shown = optimistic ?? device.name

  const save = async () => {
    if (cancelled.current) {
      cancelled.current = false
      return
    }
    setEditing(false)
    const next = draft.trim()
    if (next === device.name || !device.mac) return
    setSaving(true)
    setOptimistic(next || device.name)
    try {
      await renameDevice(device.mac, next || null)
      toast(next ? '已改名' : '已恢复自动识别的名字', { tone: 'success' })
      await onSaved()
    } catch (e) {
      setOptimistic(null)
      onError(e)
    } finally {
      setSaving(false)
    }
  }

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') {
      event.preventDefault()
      event.currentTarget.blur()
    }
    if (event.key === 'Escape') {
      // 别让 Esc 顺带把整个抽屉关了
      event.preventDefault()
      event.stopPropagation()
      cancelled.current = true
      setDraft(device.name)
      setEditing(false)
    }
  }

  if (editing) {
    return (
      <input
        autoFocus
        value={draft}
        maxLength={30}
        onChange={(event) => setDraft(event.target.value)}
        onBlur={() => void save()}
        onKeyDown={onKeyDown}
        onFocus={(event) => event.currentTarget.select()}
        placeholder="留空恢复自动识别的名字"
        aria-label="设备名称"
        className="-ml-2 h-9 w-full rounded-[10px] border border-accent bg-surface px-2 text-h2 text-text outline-none ring-[3px] ring-accent/15 placeholder:text-[14px] placeholder:font-normal"
      />
    )
  }

  return (
    <button
      type="button"
      disabled={!canEdit || saving}
      onClick={() => {
        setDraft(shown)
        setEditing(true)
      }}
      className="group -ml-2 flex h-9 max-w-full items-center gap-2 rounded-[10px] px-2 text-left transition-colors hover:bg-hover disabled:hover:bg-transparent"
      aria-label={`改名，当前为 ${shown}`}
    >
      <span className={cn('truncate text-h2', device.online ? 'text-text' : 'text-text-2')}>{shown}</span>
      {canEdit && (
        <Pencil className="size-3.5 shrink-0 text-text-4 transition-colors group-hover:text-text-2" />
      )}
    </button>
  )
}

/** 标签：chip 输入，回车添加、× 删除，每次改动立刻保存（失败回滚）。 */
function TagsEditor({
  mac,
  tags,
  onSaved,
  onError,
}: {
  mac: string
  tags: string[]
  onSaved: () => Promise<void>
  onError: (e: unknown) => void
}) {
  const [local, setLocal] = useState(tags)
  const [draft, setDraft] = useState('')
  const [hint, setHint] = useState<string | null>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const saving = useRef(0)

  // 外部（另一台设备、App 端）改了标签，且本地没有在途的保存时，跟上服务端
  useEffect(() => {
    if (saving.current === 0) setLocal(tags)
  }, [tags])

  const commit = async (next: string[]) => {
    const previous = local
    setLocal(next)
    saving.current += 1
    try {
      await setDeviceTags(mac, next)
      await onSaved()
    } catch (e) {
      setLocal(previous)
      onError(e)
    } finally {
      saving.current -= 1
    }
  }

  const add = (raw: string) => {
    const value = raw.trim().replace(/[,，]+$/, '').trim()
    setDraft(value)
    if (!value) return
    if (local.includes(value)) {
      setHint(`已经有「${value}」了`)
      return
    }
    if (local.length >= MAX_TAGS) {
      setHint(`最多 ${MAX_TAGS} 个标签`)
      return
    }
    setDraft('')
    setHint(null)
    void commit([...local, value])
  }

  return (
    <div>
      <div
        onClick={() => inputRef.current?.focus()}
        className={cn(
          'flex min-h-11 cursor-text flex-wrap items-center gap-1.5 rounded-control border border-transparent bg-sunken p-1.5',
          'transition-[border-color,background-color,box-shadow] duration-(--duration-fast)',
          'focus-within:border-accent focus-within:bg-surface focus-within:ring-[3px] focus-within:ring-accent/15',
        )}
      >
        {local.map((tag) => (
          <Badge key={tag} tone="accent" className="h-7 gap-1 rounded-[8px] pl-2.5 pr-1 text-[13px]">
            {tag}
            <button
              type="button"
              onClick={(event) => {
                event.stopPropagation()
                void commit(local.filter((item) => item !== tag))
              }}
              className="flex size-5 items-center justify-center rounded-[5px] opacity-60 transition-[opacity,background-color] hover:bg-accent/15 hover:opacity-100"
              aria-label={`删除标签 ${tag}`}
            >
              <X className="!size-3" />
            </button>
          </Badge>
        ))}
        <input
          ref={inputRef}
          value={draft}
          maxLength={MAX_TAG_LENGTH}
          onChange={(event) => {
            setHint(null)
            const value = event.target.value
            // 敲逗号（含中文逗号）也当作「添加」
            if (/[,，]$/.test(value)) add(value)
            else setDraft(value)
          }}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
              event.preventDefault()
              add(draft)
            }
          }}
          placeholder={local.length ? '添加…' : '比如：常用、访客、孩子'}
          aria-label="添加标签"
          className="h-7 min-w-[96px] flex-1 bg-transparent px-1.5 text-[13px] text-text outline-none placeholder:text-text-4"
        />
      </div>
      {hint && <p className="mt-1.5 text-caption text-warning-text">{hint}</p>}
    </div>
  )
}

/** 分组：已有分组做成一排可选胶囊，点一下就保存；最后一个「新分组」就地输入。 */
function GroupPicker({
  mac,
  value,
  groups,
  onSaved,
  onError,
}: {
  mac: string
  value: string | null
  groups: string[]
  onSaved: () => Promise<void>
  onError: (e: unknown) => void
}) {
  const toast = useToast()
  const [local, setLocal] = useState(value)
  const [creating, setCreating] = useState(false)
  const [draft, setDraft] = useState('')
  const pending = useRef(false)

  useEffect(() => {
    if (!pending.current) setLocal(value)
  }, [value])

  const choose = async (next: string | null) => {
    setCreating(false)
    setDraft('')
    if (next === local) return
    const previous = local
    setLocal(next)
    pending.current = true
    try {
      await setDeviceGroup(mac, next)
      toast(next ? `已移到「${next}」` : '已移出分组', { tone: 'success' })
      await onSaved()
    } catch (e) {
      setLocal(previous)
      onError(e)
    } finally {
      pending.current = false
    }
  }

  const options = [...new Set([...groups, ...(local ? [local] : [])])]

  const pill = (selected: boolean) =>
    cn(
      'hg-press inline-flex h-8 items-center gap-1.5 rounded-full px-3 text-[13px] font-medium',
      selected
        ? 'bg-accent-soft text-accent-text ring-1 ring-inset ring-accent/30'
        : 'bg-sunken text-text-2 hover:bg-[color-mix(in_oklab,var(--color-sunken),var(--color-text)_5%)] hover:text-text',
    )

  return (
    <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="分组">
      <button type="button" role="radio" aria-checked={local === null} className={pill(local === null)} onClick={() => void choose(null)}>
        {local === null && <Check className="size-3.5" />}
        未分组
      </button>
      {options.map((group) => (
        <button
          key={group}
          type="button"
          role="radio"
          aria-checked={local === group}
          className={pill(local === group)}
          onClick={() => void choose(group)}
        >
          {local === group && <Check className="size-3.5" />}
          {group}
        </button>
      ))}
      {creating ? (
        <input
          autoFocus
          value={draft}
          maxLength={20}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
              event.preventDefault()
              const name = draft.trim()
              if (name) void choose(name)
            }
            if (event.key === 'Escape') {
              event.preventDefault()
              event.stopPropagation()
              setCreating(false)
              setDraft('')
            }
          }}
          onBlur={() => {
            const name = draft.trim()
            if (name) void choose(name)
            else setCreating(false)
          }}
          placeholder="分组名"
          aria-label="新分组名称"
          className="h-8 w-28 rounded-full border border-accent bg-surface px-3 text-[13px] text-text outline-none ring-[3px] ring-accent/15 placeholder:text-text-4"
        />
      ) : (
        <button
          type="button"
          onClick={() => setCreating(true)}
          className="hg-press inline-flex h-8 items-center gap-1 rounded-full border border-dashed border-border-strong px-3 text-[13px] font-medium text-text-3 hover:border-text-4 hover:text-text-2"
        >
          <Plus className="size-3.5" />
          新分组
        </button>
      )}
    </div>
  )
}
