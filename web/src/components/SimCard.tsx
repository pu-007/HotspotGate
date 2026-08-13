import { useState } from 'react'
import { Loader2, SignalHigh } from 'lucide-react'

import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { formatBytes, formatDateTime } from '@/lib/format'
import {
  restoreSimData,
  setDefaultDataSim,
  setSimData,
  setSimPreference,
  type SimInfo,
} from '@/lib/api'
import { cn } from '@/lib/utils'

/** 四格信号条。用高度差表示强弱，比一串数字直观。 */
function SignalBars({ level }: { level: number }) {
  return (
    <div className="flex items-end gap-[2px]" aria-label={`信号 ${level} 格`}>
      {[1, 2, 3, 4].map((bar) => (
        <span
          key={bar}
          className={cn(
            'w-[3px] rounded-sm transition-colors',
            bar <= level ? 'bg-foreground' : 'bg-border',
          )}
          style={{ height: 4 + bar * 3 }}
        />
      ))}
    </div>
  )
}

interface Props {
  sim: SimInfo
  /** 是否只有这一张卡——只有一张时不显示「设为数据卡」 */
  soleCard: boolean
  onChanged: () => void
  onEditQuota: (sim: SimInfo) => void
  onEditUsage: (sim: SimInfo) => void
}

export function SimCard({ sim, soleCard, onChanged, onEditQuota, onEditUsage }: Props) {
  const [busy, setBusy] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const run = async (key: string, action: () => Promise<void>) => {
    setBusy(key)
    setError(null)
    try {
      await action()
      onChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : '操作失败')
    } finally {
      setBusy(null)
    }
  }

  const ratio = Math.min(1, Math.max(0, sim.usedRatio))
  const tone = sim.breached ? 'danger' : ratio >= 0.8 ? 'warning' : 'normal'

  return (
    <Card>
      <CardContent className="space-y-4 p-5">
        <div className="flex items-start gap-3">
          <div className="flex size-9 shrink-0 items-center justify-center rounded-xl border bg-muted/60">
            <SignalHigh className="size-[18px]" />
          </div>

          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="truncate text-sm font-medium">{sim.carrierName}</span>
              <Badge variant={sim.generation === 'NR' ? 'success' : 'default'}>
                {sim.generationLabel}
              </Badge>
              {sim.isDefaultData && <Badge variant="outline">数据卡</Badge>}
              {!sim.dataEnabled && <Badge variant="danger">已断网</Badge>}
            </div>

            <div className="mt-1 flex items-center gap-2 text-xs text-muted-foreground">
              <SignalBars level={sim.signalLevel} />
              <span>
                {sim.signalLabel}
                {sim.signalDbm !== null && ` · ${sim.signalDbm} dBm`}
              </span>
              <span className="opacity-40">·</span>
              <span>卡槽 {sim.slotIndex + 1}</span>
            </div>
          </div>
        </div>

        {sim.breached && (
          <Alert variant="danger">
            <AlertTitle>已达流量上限，这张卡已断网</AlertTitle>
            <AlertDescription>
              热点还开着，设备仍在局域网内，只是没有外网。
            </AlertDescription>
          </Alert>
        )}

        {/* 信号明显不对劲的两种情形，各配一个能直接点的解法。
            制式缺失比 5G 弱信号更要紧——那是配置坏了，先说那个。 */}
        {sim.radioDegraded ? (
          <Alert variant="warning">
            <AlertTitle>可用制式不全，信号会吃亏</AlertTitle>
            <AlertDescription className="space-y-2">
              <p>
                这张卡现在只开着 {sim.radioSummary}，比出厂配置少。少了回落档位，
                主用制式一弱就没得退，信号和稳定性都会明显变差。
              </p>
              <Button
                variant="outline"
                size="sm"
                disabled={busy !== null}
                onClick={() => run('repair', () => setSimPreference(sim.subId, sim.preference))}
              >
                {busy === 'repair' && <Loader2 className="size-4 animate-spin" />}
                补回制式
              </Button>
            </AlertDescription>
          </Alert>
        ) : sim.weakOn5g ? (
          <Alert variant="warning">
            <AlertTitle>5G 覆盖到这里已经很勉强</AlertTitle>
            <AlertDescription className="space-y-2">
              <p>
                格数是按 dBm 统一算的，跟 4G 一把尺子，所以这一格是真弱——
                5G 基站密度本来就不如 4G。挪个位置通常比换制式管用；要是挪不了，锁 4G 会更稳一些。
              </p>
              <Button
                variant="outline"
                size="sm"
                disabled={busy !== null}
                onClick={() => run('pref', () => setSimPreference(sim.subId, 'LTE_ONLY'))}
              >
                {busy === 'pref' && <Loader2 className="size-4 animate-spin" />}
                锁定 4G
              </Button>
            </AlertDescription>
          </Alert>
        ) : null}

        {/* 用量 */}
        <div className="space-y-2 border-t pt-4">
          <div className="flex items-baseline justify-between gap-3">
            <div>
              <p className="text-xs text-muted-foreground">本周期已用</p>
              <p className="mt-0.5 text-xl font-semibold tracking-tight tabular">
                {formatBytes(sim.consumedBytes)}
              </p>
            </div>
            <div className="text-right text-xs text-muted-foreground">
              {sim.quotaEnabled ? (
                <>
                  <p>上限 {formatBytes(sim.limitBytes)}</p>
                  <p>剩余 {formatBytes(sim.remainingBytes)}</p>
                </>
              ) : (
                <p>未设置上限</p>
              )}
            </div>
          </div>

          {sim.quotaEnabled && (
            <div className="h-2 w-full overflow-hidden rounded-full bg-muted">
              <div
                className={cn(
                  'h-full rounded-full transition-[width] duration-500',
                  tone === 'danger' && 'bg-destructive',
                  tone === 'warning' && 'bg-warning',
                  tone === 'normal' && 'bg-foreground',
                )}
                style={{ width: `${Math.max(ratio * 100, ratio > 0 ? 2 : 0)}%` }}
              />
            </div>
          )}

          {sim.periodStartAt > 0 && (
            <p className="text-xs text-muted-foreground">
              周期自 {formatDateTime(sim.periodStartAt)} 起
              {sim.periodEndAt > 0 && ` · 至 ${formatDateTime(sim.periodEndAt)}`}
            </p>
          )}
        </div>

        {error && <p className="text-xs text-destructive">{error}</p>}

        {/* 操作 */}
        <div className="flex flex-wrap gap-2 border-t pt-4">
          <Button variant="outline" size="sm" onClick={() => onEditQuota(sim)}>
            流量上限
          </Button>

          <Button
            variant="outline"
            size="sm"
            disabled={busy !== null}
            onClick={() =>
              run('pref', () =>
                setSimPreference(sim.subId, sim.preference === 'PREFER_5G' ? 'LTE_ONLY' : 'PREFER_5G'),
              )
            }
          >
            {busy === 'pref' && <Loader2 className="size-4 animate-spin" />}
            {sim.preference === 'PREFER_5G' ? '锁定 4G' : '恢复 5G'}
          </Button>

          {!soleCard && !sim.isDefaultData && (
            <Button
              variant="outline"
              size="sm"
              disabled={busy !== null}
              onClick={() => run('default', () => setDefaultDataSim(sim.subId))}
            >
              {busy === 'default' && <Loader2 className="size-4 animate-spin" />}
              设为数据卡
            </Button>
          )}

          {sim.breached ? (
            <Button
              variant="outline"
              size="sm"
              disabled={busy !== null}
              onClick={() => run('restore', () => restoreSimData(sim.subId))}
            >
              {busy === 'restore' && <Loader2 className="size-4 animate-spin" />}
              恢复上网
            </Button>
          ) : (
            <Button
              variant="outline"
              size="sm"
              disabled={busy !== null}
              onClick={() => run('data', () => setSimData(sim.subId, !sim.dataEnabled))}
            >
              {busy === 'data' && <Loader2 className="size-4 animate-spin" />}
              {sim.dataEnabled ? '断开数据' : '开启数据'}
            </Button>
          )}

          <Button variant="ghost" size="sm" onClick={() => onEditUsage(sim)}>
            调整用量
          </Button>
        </div>
      </CardContent>
    </Card>
  )
}
