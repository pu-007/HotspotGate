import { useEffect, useMemo, useRef, useState } from 'react'
import {
  CircleCheck,
  Copy,
  Gauge,
  Globe,
  KeyRound,
  Link2,
  Lock,
  LogOut,
  Network,
  Power,
  Radio,
  RefreshCw,
  ShieldCheck,
  SunMoon,
  Timer,
  TriangleAlert,
  Wifi,
} from 'lucide-react'

import { useGate } from '@/app/gate'
import { PageHeader } from '@/components/PageHeader'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Badge, Skeleton, Spinner } from '@/components/ui/feedback'
import { Input, PasswordInput } from '@/components/ui/input'
import { ListGroup, ListRow } from '@/components/ui/list'
import { SegmentedControl } from '@/components/ui/segmented'
import { Select } from '@/components/ui/select'
import { Switch } from '@/components/ui/switch'
import { useToast } from '@/components/ui/toast'
import { ThemeToggle } from '@/layout/AppShell'
import {
  updateDomain,
  updateHotspotConfig,
  updateSettings,
  type GateSettings,
  type GateState,
} from '@/lib/api'
import { copyText } from '@/lib/clipboard'
import { normalizeDomain, validateDomain } from '@/lib/domain'
import { stripProtocol } from '@/lib/format'
import { cn } from '@/lib/utils'

export function SettingsPage() {
  const { state } = useGate()

  if (!state) {
    return (
      <div aria-busy="true" aria-label="正在加载">
        <Skeleton className="h-8 w-24" />
        <Skeleton className="mt-2 h-4 w-56" />
        <div className="mt-6 space-y-6">
          {Array.from({ length: 3 }).map((_, index) => (
            <Skeleton key={index} className="h-56 rounded-card" />
          ))}
        </div>
      </div>
    )
  }

  return (
    <div>
      <PageHeader title="设置" description="开关即点即生效；改热点设置会重启一次热点" />
      <div className="grid items-start gap-7 xl:grid-cols-2 xl:gap-6">
        <div className="space-y-7">
          <HotspotGroup state={state} />
          <AccessGroup state={state} />
        </div>
        <div className="space-y-7">
          <RuntimeGroup settings={state.settings} />
          <ListGroup title="外观" style={{ animationDelay: '160ms' }}>
            <ListRow
              icon={<SunMoon />}
              iconTone="indigo"
              title="主题"
              stackOnMobile
              control={<ThemeToggle stretchOnMobile />}
            />
          </ListGroup>
          <AboutGroup state={state} />
        </div>
      </div>
    </div>
  )
}

// —— 热点 ——

const BAND_OPTIONS = [
  { value: '5', label: '5 GHz' },
  { value: '2', label: '2.4 GHz' },
  { value: 'any', label: '自动' },
]

const SECURITY_OPTIONS = [
  { value: 'WPA2', label: 'WPA2', hint: '兼容性最好' },
  { value: 'WPA3_TRANSITION', label: 'WPA2/WPA3 混合', hint: '新设备用 WPA3，老设备也能连' },
  { value: 'WPA3', label: 'WPA3', hint: '更安全，老设备可能连不上' },
  { value: 'OPEN', label: '开放（无密码）', hint: '谁都能连，不建议' },
]

const utf8Length = (text: string) => new TextEncoder().encode(text).length

/**
 * 热点设置：一张小表单，改完点保存。
 * 热点开着时保存要先确认——会重开热点，所有设备断开重连，这个页面也会断一会儿。
 * 密码框是只写的：页面不显示当前密码，留空就是不改。
 */
function HotspotGroup({ state }: { state: GateState }) {
  const { hotspot } = state
  const confirm = useConfirm()
  const toast = useToast()
  const { refresh } = useGate()
  const [ssid, setSsid] = useState(hotspot.ssid)
  const [password, setPassword] = useState('')
  const [band, setBand] = useState(hotspot.bandValue)
  const [security, setSecurity] = useState(hotspot.securityValue)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const dirty =
    ssid !== hotspot.ssid ||
    password !== '' ||
    band !== hotspot.bandValue ||
    security !== hotspot.securityValue

  // 服务端的值变了（App 上改了），而这边没在编辑，就跟上
  const dirtyRef = useRef(dirty)
  dirtyRef.current = dirty
  useEffect(() => {
    if (dirtyRef.current) return
    setSsid(hotspot.ssid)
    setBand(hotspot.bandValue)
    setSecurity(hotspot.securityValue)
  }, [hotspot.ssid, hotspot.bandValue, hotspot.securityValue])

  const reset = () => {
    setSsid(hotspot.ssid)
    setPassword('')
    setBand(hotspot.bandValue)
    setSecurity(hotspot.securityValue)
    setError(null)
  }

  const needsPassword = security !== 'OPEN'
  const ssidError = !ssid.trim()
    ? '网络名称不能空着'
    : utf8Length(ssid.trim()) > 32
      ? '最多 32 个字节，大约 10 个汉字'
      : null
  const passwordError =
    needsPassword && password && (password.length < 8 || password.length > 63) ? '密码要 8 到 63 位' : null

  const save = async () => {
    if (ssidError || passwordError) {
      setError(ssidError ?? passwordError)
      return
    }
    setError(null)
    const input = {
      ssid: ssid.trim(),
      // 留空不传，后端就沿用当前密码
      password: needsPassword && password ? password : undefined,
      band,
      security,
    }
    const credentialsChanged =
      input.ssid !== hotspot.ssid || Boolean(input.password) || security !== hotspot.securityValue

    const confirmAndSave = () =>
      confirm({
        title: '保存并重启热点？',
        description: credentialsChanged
          ? '热点会用新设置重开，所有设备都会断开。名称或密码变了，这台设备得重新连上新的 Wi-Fi 才能回到这里。'
          : '热点会用新设置重开，所有设备断开后自动重连，这个页面会断开一小会儿。',
        confirmLabel: '保存并重启',
        action: async () => {
          await updateHotspotConfig(input, { confirmed: true })
          toast('已保存，热点正在重启')
          setPassword('')
        },
      })

    if (hotspot.enabled) {
      await confirmAndSave()
      return
    }

    // 热点关着：直接存，不用确认。万一这期间热点被开起来了，后端会要求确认，再补问一次
    setSaving(true)
    try {
      await updateHotspotConfig(input, { confirmed: false })
      toast('已保存，下次开启热点时生效', { tone: 'success' })
      setPassword('')
      await refresh(true)
    } catch (e) {
      const message = e instanceof Error ? e.message : '保存没成功'
      if (message.includes('确认')) await confirmAndSave()
      else setError(message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <ListGroup
      title="热点"
      footer={hotspot.enabled ? '保存后热点会重开一次，设备断开后自动重连。' : '热点现在关着，保存后下次开启时生效。'}
    >
      <ListRow
        icon={<Wifi />}
        iconTone="brand"
        title="网络名称"
        stackOnMobile
        control={
          <Input
            size="sm"
            value={ssid}
            onChange={(event) => setSsid(event.target.value)}
            invalid={Boolean(ssidError) && ssid !== hotspot.ssid}
            aria-label="网络名称"
            className="sm:w-60"
            autoComplete="off"
            spellCheck={false}
          />
        }
      />
      <ListRow
        icon={<KeyRound />}
        iconTone="orange"
        title="密码"
        subtitle={needsPassword ? '留空就是不改' : '开放网络不需要密码'}
        stackOnMobile
        control={
          needsPassword ? (
            <PasswordInput
              size="sm"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder="留空不改"
              invalid={Boolean(passwordError)}
              aria-label="新密码"
              autoComplete="new-password"
              wrapperClassName="sm:w-60"
            />
          ) : undefined
        }
      />
      <ListRow
        icon={<Radio />}
        iconTone="sky"
        title="频段"
        subtitle={band === '5' ? '更快，穿墙稍弱' : band === '2' ? '穿墙和兼容性更好' : '交给系统挑'}
        stackOnMobile
        control={
          <SegmentedControl
            ariaLabel="频段"
            size="sm"
            value={band}
            onChange={setBand}
            options={BAND_OPTIONS}
            stretchOnMobile
          />
        }
      />
      <ListRow
        icon={<ShieldCheck />}
        iconTone="green"
        title="加密方式"
        subtitle={security === 'OPEN' ? '谁都能连上，也能打开这个后台' : undefined}
        stackOnMobile
        control={
          <Select
            size="sm"
            ariaLabel="加密方式"
            value={security}
            onChange={setSecurity}
            options={SECURITY_OPTIONS}
            className="sm:w-60"
          />
        }
      />

      {(dirty || error) && (
        <div className="hg-collapse-in flex flex-col gap-3 border-t bg-hover/60 px-4 py-3 sm:flex-row sm:items-center">
          <p className={cn('min-w-0 flex-1 text-caption', error ? 'text-danger-text' : 'text-text-3')}>
            {error ?? (hotspot.enabled ? '有改动没保存，保存时会重启热点' : '有改动没保存')}
          </p>
          <div className="flex gap-2 max-sm:[&>button]:flex-1">
            <Button variant="ghost" size="sm" onClick={reset} disabled={saving}>
              还原
            </Button>
            <Button variant="primary" size="sm" onClick={() => void save()} loading={saving} disabled={!dirty}>
              {hotspot.enabled ? '保存并重启' : '保存'}
            </Button>
          </div>
        </div>
      )}
    </ListGroup>
  )
}

// —— 后台访问 ——

function AccessGroup({ state }: { state: GateState }) {
  const { hotspot, access } = state
  const { refresh, authEnabled, signOut } = useGate()
  const toast = useToast()
  const [enabled, setEnabled] = useState<boolean | null>(null)
  const [switching, setSwitching] = useState(false)
  const [domain, setDomain] = useState(access.domain)
  const [savingDomain, setSavingDomain] = useState(false)
  const [serverError, setServerError] = useState<string | null>(null)

  const domainOn = enabled ?? access.domainEnabled
  useEffect(() => setEnabled(null), [access.domainEnabled])

  const editing = normalizeDomain(domain) !== access.domain
  const domainRef = useRef(editing)
  domainRef.current = editing
  useEffect(() => {
    if (!domainRef.current) setDomain(access.domain)
  }, [access.domain])

  const validation = editing ? validateDomain(domain) : null

  const toggle = async (next: boolean) => {
    setEnabled(next)
    setSwitching(true)
    try {
      await updateDomain({ enabled: next })
      await refresh(true)
    } catch (e) {
      setEnabled(null)
      toast(e instanceof Error ? e.message : '没切换成功', { tone: 'error' })
    } finally {
      setSwitching(false)
    }
  }

  const saveDomain = async () => {
    if (validation) return
    setSavingDomain(true)
    setServerError(null)
    try {
      await updateDomain({ domain: normalizeDomain(domain) })
      setDomain(normalizeDomain(domain))
      toast('域名已保存，正在生效', { tone: 'success' })
      await refresh(true)
    } catch (e) {
      setServerError(e instanceof Error ? e.message : '保存没成功')
    } finally {
      setSavingDomain(false)
    }
  }

  const domainStatus = !domainOn ? (
    '关着时只能用 IP 地址打开后台'
  ) : switching || (access.domainEnabled && !access.domainActive && !access.domainError) ? (
    <span className="inline-flex items-center gap-1.5">
      <Spinner className="size-3" />
      正在生效…
    </span>
  ) : access.domainError ? (
    <span className="inline-flex items-start gap-1 text-warning-text">
      <TriangleAlert className="mt-px size-3.5 shrink-0" />
      {access.domainError}
    </span>
  ) : (
    <span className="inline-flex items-center gap-1 text-success-text">
      <CircleCheck className="size-3.5" />
      已生效，连着热点的设备都能用它打开后台
    </span>
  )

  return (
    <ListGroup title="后台访问" style={{ animationDelay: '40ms' }}>
      <ListRow
        icon={<Globe />}
        iconTone="accent"
        title="后台地址"
        subtitle={hotspot.domainUrl ? '换了 IP 也不变' : '固定域名生效后显示'}
        control={<CopyValue url={hotspot.domainUrl} empty="未生效" />}
      />
      <ListRow
        icon={<Network />}
        iconTone="sky"
        title="IP 地址"
        subtitle="域名打不开时用"
        control={<CopyValue url={hotspot.webUrl} empty="热点没开" />}
      />
      <ListRow
        icon={<Link2 />}
        iconTone="teal"
        title="固定域名"
        subtitle={domainStatus}
        control={
          <Switch checked={domainOn} onCheckedChange={toggle} loading={switching} aria-label="固定域名" />
        }
        below={
          domainOn ? (
            <div className="hg-collapse-in">
              <div className="flex gap-2">
                <Input
                  size="sm"
                  value={domain}
                  onChange={(event) => {
                    setDomain(event.target.value)
                    setServerError(null)
                  }}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter' && editing && !validation) void saveDomain()
                  }}
                  invalid={Boolean(validation || serverError)}
                  placeholder="gate.lan"
                  aria-label="域名"
                  autoCapitalize="off"
                  autoCorrect="off"
                  spellCheck={false}
                  className="font-mono"
                />
                {editing && (
                  <Button
                    variant="primary"
                    size="sm"
                    className="h-9"
                    onClick={() => void saveDomain()}
                    loading={savingDomain}
                    disabled={Boolean(validation)}
                  >
                    保存
                  </Button>
                )}
              </div>
              <p className={cn('mt-1.5 text-caption', validation || serverError ? 'text-danger-text' : 'text-text-3')}>
                {validation ??
                  serverError ??
                  (editing
                    ? `保存后用 http://${normalizeDomain(domain)}:${access.port} 打开后台`
                    : `打开 http://${access.domain || 'gate.lan'}:${access.port} 就能进后台`)}
              </p>
            </div>
          ) : undefined
        }
      />
      <ListRow
        icon={<Lock />}
        iconTone="slate"
        title="登录保护"
        subtitle={
          authEnabled
            ? '账号密码只能在手机 App 上改，网页端看不到也改不了'
            : '在手机 App 里设好账号密码就会开启'
        }
        control={authEnabled ? <Badge tone="success">已开启</Badge> : <Badge tone="warning">未开启</Badge>}
      />
      {authEnabled && (
        <ListRow
          icon={<LogOut />}
          iconTone="red"
          title="退出登录"
          subtitle="这台设备要重新输入账号密码才能进来"
          onClick={() => void signOut()}
          chevron
        />
      )}
    </ListGroup>
  )
}

function CopyValue({ url, empty }: { url: string | null; empty: string }) {
  const toast = useToast()
  if (!url) return <span className="text-callout text-text-4">{empty}</span>
  return (
    <button
      type="button"
      onClick={async () => {
        const ok = await copyText(url)
        toast(ok ? '已复制' : '复制没成功', { tone: ok ? 'success' : 'error' })
      }}
      className="group -mr-1.5 inline-flex max-w-[52vw] items-center gap-1.5 rounded-[8px] px-1.5 py-1 font-mono text-[13px] tracking-tight text-text-2 transition-colors hover:bg-hover hover:text-text sm:max-w-none"
      aria-label={`复制 ${url}`}
    >
      <span className="truncate">{stripProtocol(url)}</span>
      <Copy className="size-3.5 shrink-0 text-text-4 transition-colors group-hover:text-text-2" />
    </button>
  )
}

// —— 运行与统计 ——

const INTERVAL_OPTIONS = [1000, 2000, 3000, 5000].map((value) => ({
  value: String(value),
  label: `${value / 1000} 秒`,
}))

/**
 * 开关即点即生效：先把开关拨过去（乐观更新），请求失败再拨回来并提示。
 * 乐观值一直保留到服务端回显一致为止，免得「拨过去 → 弹回来 → 再过去」闪一下。
 */
function RuntimeGroup({ settings }: { settings: GateSettings }) {
  const { refresh } = useGate()
  const toast = useToast()
  const [pending, setPending] = useState<Partial<GateSettings>>({})

  useEffect(() => {
    setPending((current) => {
      const next = { ...current }
      let changed = false
      for (const key of Object.keys(current) as Array<keyof GateSettings>) {
        if (settings[key] === current[key]) {
          delete next[key]
          changed = true
        }
      }
      return changed ? next : current
    })
  }, [settings])

  const value = <K extends keyof GateSettings>(key: K): GateSettings[K] =>
    (key in pending ? pending[key] : settings[key]) as GateSettings[K]

  const update = async <K extends keyof GateSettings>(key: K, next: GateSettings[K]) => {
    setPending((current) => ({ ...current, [key]: next }))
    try {
      await updateSettings({ [key]: next } as Partial<GateSettings>)
      await refresh(true)
      // 兜底：服务端一直没回显（比如旧版后端不认这个字段），几秒后以服务端为准
      window.setTimeout(
        () =>
          setPending((current) => {
            if (!(key in current)) return current
            const rest = { ...current }
            delete rest[key]
            return rest
          }),
        6000,
      )
    } catch (e) {
      setPending((current) => {
        const rest = { ...current }
        delete rest[key]
        return rest
      })
      toast(e instanceof Error ? `没保存上：${e.message}` : '没保存上，再试一次', { tone: 'error' })
    }
  }

  const toggles: Array<{
    key: 'autoStartOnBoot' | 'autoEnableHotspot' | 'keepHotspotAlive' | 'preciseClientTraffic'
    title: string
    subtitle: string
    icon: React.ReactNode
    tone: 'green' | 'brand' | 'teal' | 'orange'
  }> = [
    { key: 'autoStartOnBoot', title: '开机自启', subtitle: '手机开机后自动在后台跑起来', icon: <Power />, tone: 'green' },
    { key: 'autoEnableHotspot', title: '自动开启热点', subtitle: '服务起来后马上把热点打开', icon: <Wifi />, tone: 'brand' },
    { key: 'keepHotspotAlive', title: '掉线自动恢复', subtitle: '热点意外断开时自动重开', icon: <RefreshCw />, tone: 'teal' },
    {
      key: 'preciseClientTraffic',
      title: '精确分设备流量',
      subtitle: '关掉硬件加速换准确统计，略费电',
      icon: <Gauge />,
      tone: 'orange',
    },
  ]

  const interval = String(value('refreshIntervalMs'))
  const intervalOptions = useMemo(
    () =>
      INTERVAL_OPTIONS.some((option) => option.value === interval)
        ? INTERVAL_OPTIONS
        : [...INTERVAL_OPTIONS, { value: interval, label: `${Number(interval) / 1000} 秒` }],
    [interval],
  )

  return (
    <ListGroup title="运行与统计" footer="这些开关立刻生效，手机上的 App 会同步显示。" style={{ animationDelay: '80ms' }}>
      {toggles.map((item) => (
        <ListRow
          key={item.key}
          icon={item.icon}
          iconTone={item.tone}
          title={item.title}
          subtitle={item.subtitle}
          titleId={`setting-${item.key}`}
          control={
            <Switch
              checked={Boolean(value(item.key))}
              onCheckedChange={(next) => void update(item.key, next)}
              loading={item.key in pending}
              aria-labelledby={`setting-${item.key}`}
            />
          }
        />
      ))}
      <ListRow
        icon={<Timer />}
        iconTone="violet"
        title="刷新间隔"
        subtitle="越短越实时，也越费电"
        stackOnMobile
        control={
          <SegmentedControl
            ariaLabel="刷新间隔"
            size="sm"
            value={interval}
            onChange={(next) => void update('refreshIntervalMs', Number(next))}
            options={intervalOptions}
            stretchOnMobile
          />
        }
      />
    </ListGroup>
  )
}

// —— 关于 ——

function AboutGroup({ state }: { state: GateState }) {
  const { hotspot, server, access } = state
  const rows: Array<[string, React.ReactNode]> = [
    ['版本', server.version ? `v${server.version.replace(/^v/, '')}` : '—'],
    ['网关地址', <span className="font-mono">{hotspot.gatewayIp ?? '—'}</span>],
    ['热点网卡', <span className="font-mono">{hotspot.interface ?? '—'}</span>],
    ['Web 端口', <span className="font-mono">{access.port || server.port}</span>],
    [
      'Root 权限',
      hotspot.rootAvailable ? (
        <span className="inline-flex items-center gap-1 text-success-text">
          <CircleCheck className="size-3.5" />
          已获取
        </span>
      ) : (
        <span className="inline-flex items-center gap-1 text-danger-text">
          <TriangleAlert className="size-3.5" />
          没拿到
        </span>
      ),
    ],
  ]
  return (
    <ListGroup title="关于" style={{ animationDelay: '200ms' }}>
      {rows.map(([label, content]) => (
        <ListRow
          key={label}
          title={<span className="font-normal text-text-2">{label}</span>}
          control={<span className="text-[13px] text-text">{content}</span>}
        />
      ))}
    </ListGroup>
  )
}
