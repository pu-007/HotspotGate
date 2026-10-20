import { useEffect, useState } from 'react'
import { CardSim, Check, Gauge, PencilLine, SignalHigh } from 'lucide-react'

import { useGate } from '@/app/gate'
import { RingProgress, SignalBars, usageTone } from '@/components/Meters'
import { PageHeader } from '@/components/PageHeader'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Dialog, useConfirm, type ConfirmOptions } from '@/components/ui/dialog'
import { Badge, Banner, EmptyState, Skeleton } from '@/components/ui/feedback'
import { Field, Input } from '@/components/ui/input'
import { SegmentedControl } from '@/components/ui/segmented'
import { Select } from '@/components/ui/select'
import { Switch } from '@/components/ui/switch'
import { useToast } from '@/components/ui/toast'
import {
  PERIOD_LABELS,
  restoreSimData,
  setDefaultDataSim,
  setSimData,
  setSimPreference,
  setSimQuota,
  setSimUsage,
  type QuotaPeriod,
  type SimInfo,
} from '@/lib/api'
import { formatBytes, formatDate, formatLimit, formatPercent, splitUnit } from '@/lib/format'
import { cn } from '@/lib/utils'

const GB = 1024 ** 3

export function SimPage() {
  const { state } = useGate()
  const [quotaSim, setQuotaSim] = useState<SimInfo | null>(null)
  const [usageSim, setUsageSim] = useState<SimInfo | null>(null)

  if (!state) {
    return (
      <div aria-busy="true" aria-label="正在加载">
        <Skeleton className="h-8 w-24" />
        <Skeleton className="mt-2 h-4 w-48" />
        <div className="mt-6 grid gap-4 xl:grid-cols-2">
          {Array.from({ length: 2 }).map((_, index) => (
            <Skeleton key={index} className="h-[420px] rounded-card" />
          ))}
        </div>
      </div>
    )
  }

  const sims = state.sims
  const dataSim = sims.find((sim) => sim.isDefaultData)

  return (
    <div>
      <PageHeader
        title="SIM 卡"
        description={
          sims.length === 0
            ? '热点的上网流量来自这里'
            : dataSim
              ? dataSim.inService === false
                ? `${sims.length} 张卡 · 数据卡「${dataSim.carrierName}」现在没信号`
                : `${sims.length} 张卡 · 热点正走「${dataSim.carrierName}」上网`
              : `${sims.length} 张卡`
        }
      />

      {sims.length === 0 ? (
        <Card className="hg-rise">
          <EmptyState
            icon={<CardSim />}
            title="没有读到 SIM 卡"
            description="确认卡已经插好，并且手机上的 HotspotGate 拿到了 root 权限"
          />
        </Card>
      ) : (
        <div className="grid items-start gap-4 sm:gap-5 xl:grid-cols-2">
          {sims.map((sim, index) => (
            <SimCard
              key={sim.subId}
              sim={sim}
              soleCard={sims.length === 1}
              rise={index + 1}
              onEditQuota={() => setQuotaSim(sim)}
              onEditUsage={() => setUsageSim(sim)}
            />
          ))}
        </div>
      )}

      <QuotaDialog sim={quotaSim} onClose={() => setQuotaSim(null)} />
      <UsageDialog sim={usageSim} onClose={() => setUsageSim(null)} />
    </div>
  )
}

function SimCard({
  sim,
  soleCard,
  rise,
  onEditQuota,
  onEditUsage,
}: {
  sim: SimInfo
  soleCard: boolean
  rise: number
  onEditQuota: () => void
  onEditUsage: () => void
}) {
  const confirm = useConfirm()
  const toast = useToast()
  const { refresh } = useGate()
  const name = sim.carrierName || sim.displayName || `卡槽 ${sim.slotIndex + 1}`

  /** 所有改联网状态的操作：先确认 → 执行中按钮转圈 → 结果 toast → 立刻回显。 */
  const act = (options: Omit<ConfirmOptions, 'action'>, run: () => Promise<void>, done: string) =>
    void confirm({
      ...options,
      action: async () => {
        await run()
        toast(done, { tone: 'success' })
        await refresh(true)
      },
    })

  const switchPreference = (preference: SimInfo['preference']) =>
    act(
      preference === 'LTE_ONLY'
        ? {
            title: `「${name}」切到仅 4G？`,
            description: '锁定 4G 信号更稳、也更省电。切换时会断网几秒，连着的设备会自己恢复。',
            confirmLabel: '切到仅 4G',
          }
        : {
            title: `「${name}」切回 5G 优先？`,
            description: '有 5G 信号就用 5G。切换时会断网几秒，连着的设备会自己恢复。',
            confirmLabel: '切到 5G 优先',
          },
      () => setSimPreference(sim.subId, preference),
      preference === 'LTE_ONLY' ? '已切到仅 4G' : '已切到 5G 优先',
    )

  const toggleData = (enabled: boolean) =>
    act(
      enabled
        ? {
            title: `打开「${name}」的移动数据？`,
            description: sim.isDefaultData
              ? '热点会恢复外网，流量按这张卡的套餐计。'
              : '这张卡会开始联网。它不是数据卡，热点的流量仍然走数据卡。',
            confirmLabel: '打开数据',
          }
        : {
            title: `断开「${name}」的移动数据？`,
            description: sim.isDefaultData
              ? '热点还开着，但连着的设备都会没有外网，直到你重新打开。'
              : '这张卡会停止联网，不影响热点当前走的数据卡。',
            confirmLabel: '断开数据',
            tone: 'danger',
          },
      () => setSimData(sim.subId, enabled),
      enabled ? '已打开移动数据' : '已断开移动数据',
    )

  const makeDefault = () =>
    act(
      {
        title: `把「${name}」设为数据卡？`,
        description: '热点的上网流量会改走这张卡，切换时会断网几秒。',
        confirmLabel: '设为数据卡',
      },
      () => setDefaultDataSim(sim.subId),
      '已设为数据卡',
    )

  const restore = () =>
    act(
      {
        title: `恢复「${name}」上网？`,
        description: '这张卡已经超过你设的流量上限。恢复后会继续联网计费，本周期内不再自动断开。',
        confirmLabel: '恢复上网',
      },
      () => restoreSimData(sim.subId),
      '已恢复上网',
    )

  const repair = () =>
    act(
      {
        title: '补回可用制式？',
        description: '把这张卡的制式恢复成出厂配置，少掉的回落档位会补回来。切换时会断网几秒。',
        confirmLabel: '补回制式',
      },
      () => setSimPreference(sim.subId, sim.preference),
      '已补回制式',
    )

  const ratio = sim.quotaEnabled ? sim.usedRatio : null
  const tone = usageTone(sim.usedRatio, sim.breached)
  // 没注册上网络：制式、信号强度都无从谈起
  const inService = sim.inService !== false

  return (
    <Card rise={rise} className="min-w-0 overflow-hidden">
      {(sim.breached || sim.radioDegraded || sim.weakOn5g) && (
        <div className="space-y-2 px-4 pt-4 sm:px-5 sm:pt-5">
          {sim.breached && (
            <Banner
              tone="danger"
              title="已超出流量上限，这张卡断网了"
              description="热点还开着，设备还在局域网里，只是没有外网。"
              action={
                <Button variant="secondary" size="sm" onClick={restore}>
                  恢复上网
                </Button>
              }
            />
          )}
          {/* 制式缺失比 5G 弱信号更要紧——那是配置坏了，先说那个 */}
          {sim.radioDegraded ? (
            <Banner
              tone="warning"
              title="可用制式不全，信号会吃亏"
              description={`现在只开着 ${sim.radioSummary || '部分制式'}，比出厂配置少。主用制式一弱就没得退。`}
              action={
                <Button variant="secondary" size="sm" onClick={repair}>
                  补回制式
                </Button>
              }
            />
          ) : sim.weakOn5g ? (
            <Banner
              tone="warning"
              icon={<SignalHigh />}
              title="5G 信号偏弱"
              description="这里的 5G 覆盖比较勉强。挪个位置通常更管用；挪不了的话，锁 4G 会更稳。"
              action={
                <Button variant="secondary" size="sm" onClick={() => switchPreference('LTE_ONLY')}>
                  锁定 4G
                </Button>
              }
            />
          ) : null}
        </div>
      )}

      {/* 头部：运营商 + 制式 + 数据卡 */}
      <div className="flex items-start gap-3 px-4 pt-4 sm:px-5 sm:pt-5">
        <span className="flex size-10 shrink-0 items-center justify-center rounded-block bg-accent-soft text-accent-text">
          <CardSim className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-1.5">
            <h2 className="mr-0.5 truncate text-h3 text-text">{name}</h2>
            {inService ? (
              <Badge tone={sim.generation === 'NR' ? 'success' : 'neutral'}>{sim.generationLabel}</Badge>
            ) : (
              <Badge tone="warning">无服务</Badge>
            )}
            {sim.isDefaultData && <Badge tone="accent">数据卡</Badge>}
            {sim.isDefaultData && !sim.dataEnabled && <Badge tone="danger">已断网</Badge>}
          </div>
          <p className="mt-1 flex items-center gap-2 text-caption text-text-3">
            <SignalBars level={inService ? sim.signalLevel : 0} />
            {inService ? (
              <span>
                {sim.signalLabel}
                {sim.signalDbm !== null && (
                  <span className="tabular-nums"> · {String(sim.signalDbm).replace('-', '\u2212')} dBm</span>
                )}
              </span>
            ) : (
              <span>没信号</span>
            )}
            <span className="text-text-4">·</span>
            <span>卡槽 {sim.slotIndex + 1}</span>
          </p>
        </div>
      </div>

      {/* 用量：环 + 读数；按钮在手机上单独占一行，桌面上跟在读数下面 */}
      <div className="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-5 px-4 py-5 sm:gap-x-6 sm:px-5">
        <div className="sm:row-span-2">
        <RingProgress
          ratio={ratio}
          tone={tone}
          size={112}
          label={
            sim.quotaEnabled
              ? `已用 ${formatPercent(sim.usedRatio)}，${formatBytes(sim.consumedBytes)} / ${formatLimit(sim.limitBytes)}`
              : `已用 ${formatBytes(sim.consumedBytes)}，未设上限`
          }
        >
          {sim.quotaEnabled ? (
            <>
              <span
                className={cn(
                  'text-[22px] font-semibold leading-7 tabular-nums',
                  tone === 'danger' ? 'text-danger-text' : tone === 'warning' ? 'text-warning-text' : 'text-text',
                )}
              >
                {formatPercent(sim.usedRatio)}
              </span>
              <span className="text-micro text-text-3">{sim.breached ? '已超限' : '已用'}</span>
            </>
          ) : (
            <>
              <Gauge className="size-5 text-text-4" />
              <span className="mt-1 text-micro text-text-3">未设上限</span>
            </>
          )}
        </RingProgress>
        </div>

        <div className="min-w-0">
          <p className="text-caption text-text-3">本周期已用</p>
          <p className="mt-0.5 text-metric tabular-nums text-text">
            {splitUnit(formatBytes(sim.consumedBytes))[0]}
            <span className="ml-1 text-[15px] font-medium text-text-3">
              {splitUnit(formatBytes(sim.consumedBytes))[1]}
            </span>
          </p>
          <p className="mt-0.5 truncate text-callout text-text-2">
            {sim.quotaEnabled
              ? sim.breached
                ? `超出 ${formatBytes(sim.consumedBytes - sim.limitBytes)} · 上限 ${formatLimit(sim.limitBytes)}`
                : `共 ${formatLimit(sim.limitBytes)} · 剩 ${formatBytes(sim.remainingBytes)}`
              : '还没设流量上限'}
          </p>
          {sim.periodStartAt > 0 && (
            <p className="mt-0.5 truncate text-caption text-text-3">
              {sim.periodEndAt > 0
                ? `${formatDate(sim.periodStartAt)} – ${formatDate(sim.periodEndAt - 1)}`
                : `${formatDate(sim.periodStartAt)} 起，手动重置`}
            </p>
          )}
        </div>

        <div className="col-span-2 mt-4 flex gap-2 max-sm:[&>button]:flex-1 sm:col-span-1 sm:col-start-2 sm:mt-3">
          <Button variant="secondary" size="sm" icon={<Gauge />} onClick={onEditQuota}>
            流量上限
          </Button>
          <Button variant="secondary" size="sm" icon={<PencilLine />} onClick={onEditUsage}>
            校准用量
          </Button>
        </div>
      </div>

      {/* 控制 */}
      <div className="border-t">
        <ControlRow
          title="网络偏好"
          subtitle={sim.preference === 'PREFER_5G' ? '有 5G 信号就用 5G' : '锁定 4G，信号更稳、更省电'}
        >
          <SegmentedControl
            ariaLabel={`${name} 的网络偏好`}
            size="sm"
            value={sim.preference}
            onChange={switchPreference}
            options={[
              { value: 'PREFER_5G', label: '5G 优先' },
              { value: 'LTE_ONLY', label: '仅 4G' },
            ]}
          />
        </ControlRow>
        <ControlRow
          title="移动数据"
          subtitle={
            sim.dataEnabled
              ? sim.isDefaultData
                ? inService
                  ? '开着，热点正用它上网'
                  : '开着，但这张卡现在没信号'
                : '开着'
              : sim.breached
                ? '超出上限后自动断开了'
                : '关着'
          }
        >
          <Switch checked={sim.dataEnabled} onCheckedChange={toggleData} aria-label={`${name} 的移动数据`} />
        </ControlRow>
        {!soleCard && (
          <ControlRow
            title="数据卡"
            subtitle={sim.isDefaultData ? '热点的上网流量走这张卡' : '热点现在没走这张卡'}
          >
            {sim.isDefaultData ? (
              <span className="inline-flex items-center gap-1 text-callout font-medium text-accent-text">
                <Check className="size-4" />
                当前
              </span>
            ) : (
              <Button variant="tonal" size="sm" onClick={makeDefault}>
                设为数据卡
              </Button>
            )}
          </ControlRow>
        )}
      </div>
    </Card>
  )
}

function ControlRow({
  title,
  subtitle,
  children,
}: {
  title: string
  subtitle: string
  children: React.ReactNode
}) {
  return (
    <div className="relative flex min-h-[56px] items-center gap-3 px-4 py-2.5 not-first:before:absolute not-first:before:left-4 not-first:before:right-0 not-first:before:top-0 not-first:before:h-px not-first:before:bg-border sm:px-5 sm:not-first:before:left-5">
      <div className="min-w-0 flex-1">
        <p className="text-[14px] font-medium text-text">{title}</p>
        <p className="mt-0.5 truncate text-caption text-text-3">{subtitle}</p>
      </div>
      <div className="flex shrink-0 items-center">{children}</div>
    </div>
  )
}

const PERIOD_OPTIONS = (Object.keys(PERIOD_LABELS) as QuotaPeriod[]).map((value) => ({
  value,
  label: PERIOD_LABELS[value],
}))

const DAY_OPTIONS = Array.from({ length: 28 }, (_, index) => ({
  value: String(index + 1),
  label: `每月 ${index + 1} 日`,
}))

/** 流量上限：只写配置、不动联网状态，所以保存不再确认。只提交改过的字段。 */
function QuotaDialog({ sim, onClose }: { sim: SimInfo | null; onClose: () => void }) {
  const { refresh } = useGate()
  const toast = useToast()
  const [shown, setShown] = useState<SimInfo | null>(sim)
  const [enabled, setEnabled] = useState(false)
  const [limit, setLimit] = useState('')
  const [period, setPeriod] = useState<QuotaPeriod>('MONTHLY')
  const [resetDay, setResetDay] = useState('1')
  const [touched, setTouched] = useState({ period: false, resetDay: false })
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!sim) return
    setShown(sim)
    setEnabled(sim.quotaEnabled)
    setLimit(sim.limitBytes > 0 ? trimNumber(sim.limitBytes / GB) : '')
    setPeriod(sim.period ?? 'MONTHLY')
    setResetDay(String(sim.resetDay ?? 1))
    setTouched({ period: false, resetDay: false })
    setError(null)
  }, [sim])

  const gb = Number(limit)
  const invalid = enabled && (!Number.isFinite(gb) || gb <= 0)

  const save = async () => {
    if (!shown) return
    if (invalid) {
      setError('填一个大于 0 的上限')
      return
    }
    setSaving(true)
    setError(null)
    try {
      await setSimQuota(shown.subId, {
        enabled,
        ...(enabled ? { limitBytes: Math.round(gb * GB) } : {}),
        // 旧版后端不告诉我们当前周期：用户没碰过就别提交，免得把他在 App 里设的账单日冲掉
        ...(touched.period || shown.period ? { period } : {}),
        ...(period === 'MONTHLY' && (touched.resetDay || shown.resetDay) ? { resetDay: Number(resetDay) } : {}),
      })
      toast('流量上限已保存', { tone: 'success' })
      onClose()
      await refresh(true)
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存没成功')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog
      open={Boolean(sim)}
      onOpenChange={(open) => !open && onClose()}
      dismissible={!saving}
      size="md"
      title="流量上限"
      description={`${shown?.carrierName ?? ''} · 统计这张卡的全部移动数据，含手机自己用掉的部分`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button variant="primary" onClick={save} loading={saving}>
            保存
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <label className="flex cursor-pointer items-center gap-3 rounded-block border px-4 py-3 transition-colors hover:bg-hover">
          <div className="min-w-0 flex-1">
            <p className="text-[14px] font-medium text-text">启用流量上限</p>
            <p className="mt-0.5 text-caption text-text-3">用超了自动断开这张卡的数据，热点本身不断</p>
          </div>
          <Switch checked={enabled} onCheckedChange={setEnabled} aria-label="启用流量上限" />
        </label>

        {enabled && (
          <div className="hg-collapse-in space-y-4">
            <Field label="上限" error={invalid && limit !== '' ? '填一个大于 0 的数' : undefined}>
              {({ id, describedBy }) => (
                <Input
                  id={id}
                  aria-describedby={describedBy}
                  inputMode="decimal"
                  value={limit}
                  invalid={invalid && limit !== ''}
                  onChange={(event) => setLimit(event.target.value.replace(/[^\d.]/g, ''))}
                  placeholder="80"
                  trailing={<span className="pr-3 text-callout text-text-3">GB</span>}
                />
              )}
            </Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="统计周期">
                {({ id }) => (
                  <Select
                    id={id}
                    value={period}
                    onChange={(value) => {
                      setPeriod(value)
                      setTouched((t) => ({ ...t, period: true }))
                    }}
                    options={PERIOD_OPTIONS}
                  />
                )}
              </Field>
              {period === 'MONTHLY' && (
                <Field label="账单日">
                  {({ id }) => (
                    <Select
                      id={id}
                      value={resetDay}
                      onChange={(value) => {
                        setResetDay(value)
                        setTouched((t) => ({ ...t, resetDay: true }))
                      }}
                      options={DAY_OPTIONS}
                    />
                  )}
                </Field>
              )}
            </div>
            {period === 'MONTHLY' && (
              <p className="-mt-1 text-caption text-text-3">账单日填运营商的出账日，用量口径才对得上</p>
            )}
          </div>
        )}

        {error && <p role="alert" className="text-callout text-danger-text">{error}</p>}
      </div>
    </Dialog>
  )
}

/**
 * 校准已用量。应用只统计得到它运行之后的流量，照着运营商 App 的数字填进来，上限才算得准。
 * 清零 = 填 0 保存：「填数字 → 点保存」两步本身就构成确认。
 */
function UsageDialog({ sim, onClose }: { sim: SimInfo | null; onClose: () => void }) {
  const { refresh } = useGate()
  const toast = useToast()
  const [shown, setShown] = useState<SimInfo | null>(sim)
  const [value, setValue] = useState('0')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!sim) return
    setShown(sim)
    setValue(trimNumber(sim.consumedBytes / GB, 2))
    setError(null)
  }, [sim])

  const parsed = Number(value)
  const invalid = value === '' || !Number.isFinite(parsed) || parsed < 0
  const bytes = invalid ? 0 : Math.round(parsed * GB)
  const willRestore = Boolean(shown?.breached && !invalid && bytes < (shown?.limitBytes ?? 0))

  const save = async () => {
    if (!shown || invalid) return
    setSaving(true)
    setError(null)
    try {
      await setSimUsage(shown.subId, bytes)
      toast(bytes === 0 ? '已清零' : '用量已校准', { tone: 'success' })
      onClose()
      await refresh(true)
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存没成功')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog
      open={Boolean(sim)}
      onOpenChange={(open) => !open && onClose()}
      dismissible={!saving}
      size="md"
      title="校准已用量"
      description="应用只统计得到它运行之后的流量。照着运营商 App 里的实际用量填进来，上限才算得准。"
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button variant="primary" onClick={save} loading={saving} disabled={invalid}>
            保存
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <Field
          label={
            <span className="flex items-center justify-between">
              <span>{shown?.carrierName} 本周期已用</span>
              <button
                type="button"
                onClick={() => setValue('0')}
                className="rounded-[6px] px-1.5 py-0.5 text-caption font-medium text-accent hover:bg-accent-soft"
              >
                清零
              </button>
            </span>
          }
          error={invalid ? '填一个不小于 0 的数' : undefined}
          hint={
            !invalid
              ? `将记为 ${formatBytes(bytes)}${shown?.quotaEnabled && shown.limitBytes > 0 ? ` · 上限 ${formatLimit(shown.limitBytes)}` : ''}`
              : undefined
          }
        >
          {({ id, describedBy }) => (
            <Input
              id={id}
              aria-describedby={describedBy}
              inputMode="decimal"
              value={value}
              invalid={invalid}
              onChange={(event) => setValue(event.target.value.replace(/[^\d.]/g, ''))}
              trailing={<span className="pr-3 text-callout text-text-3">GB</span>}
            />
          )}
        </Field>

        {willRestore && (
          <Banner tone="success" title="改到上限以下，这张卡会自动恢复上网" />
        )}
        {error && <p role="alert" className="text-callout text-danger-text">{error}</p>}
      </div>
    </Dialog>
  )
}

function trimNumber(value: number, digits = 1): string {
  return value.toFixed(digits).replace(/\.?0+$/, '') || '0'
}
