import { useEffect, useState } from 'react'
import { Loader2 } from 'lucide-react'

import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { PERIOD_LABELS, setSimQuota, type QuotaPeriod, type SimInfo } from '@/lib/api'
import { cn } from '@/lib/utils'

const GB = 1024 * 1024 * 1024
const PERIODS: QuotaPeriod[] = ['MONTHLY', 'ROLLING_30D', 'MANUAL']

interface Props {
  sim: SimInfo | null
  onClose: () => void
  onSaved: () => void
}

/** 单张 SIM 卡的流量上限设置。 */
export function SimQuotaDialog({ sim, onClose, onSaved }: Props) {
  const [enabled, setEnabled] = useState(false)
  const [limitGb, setLimitGb] = useState('80')
  const [period, setPeriod] = useState<QuotaPeriod>('MONTHLY')
  const [resetDay, setResetDay] = useState('1')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!sim) return
    setEnabled(sim.quotaEnabled)
    setLimitGb(sim.limitBytes > 0 ? String(Math.round(sim.limitBytes / GB)) : '80')
    setPeriod('MONTHLY')
    setResetDay('1')
    setError(null)
  }, [sim])

  const save = async () => {
    if (!sim) return
    const gb = Number(limitGb)
    if (enabled && (!Number.isFinite(gb) || gb <= 0)) {
      setError('请填写大于 0 的上限')
      return
    }

    setSaving(true)
    setError(null)
    try {
      await setSimQuota(sim.subId, {
        enabled,
        limitBytes: Math.round(gb * GB),
        period,
        resetDay: Number(resetDay) || 1,
      })
      onSaved()
      onClose()
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={Boolean(sim)} onOpenChange={(open) => !open && !saving && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>流量上限</DialogTitle>
          <DialogDescription>
            {sim?.carrierName} · 统计这张卡的全部移动数据，含手机自己用掉的部分
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4 py-2">
          <button
            type="button"
            onClick={() => setEnabled(!enabled)}
            className="flex w-full items-center justify-between rounded-lg border p-3 text-left transition-colors hover:bg-accent/40"
          >
            <div>
              <p className="text-sm font-medium">启用流量上限</p>
              <p className="mt-0.5 text-xs text-muted-foreground">
                超出后自动断开这张卡的数据，热点不断
              </p>
            </div>
            <span
              className={cn(
                'relative h-6 w-11 shrink-0 rounded-full transition-colors',
                enabled ? 'bg-primary' : 'bg-border',
              )}
            >
              <span
                className={cn(
                  'absolute top-0.5 size-5 rounded-full bg-card transition-[left]',
                  enabled ? 'left-[22px]' : 'left-0.5',
                )}
              />
            </span>
          </button>

          {enabled && (
            <>
              <div className="space-y-1.5">
                <Label htmlFor="limit">上限（GB）</Label>
                <Input
                  id="limit"
                  inputMode="numeric"
                  value={limitGb}
                  onChange={(event) => setLimitGb(event.target.value.replace(/\D/g, ''))}
                  placeholder="80"
                />
              </div>

              <div className="space-y-1.5">
                <Label>统计周期</Label>
                <div className="flex flex-wrap gap-1.5">
                  {PERIODS.map((item) => (
                    <Button
                      key={item}
                      size="sm"
                      variant={item === period ? 'secondary' : 'ghost'}
                      onClick={() => setPeriod(item)}
                    >
                      {PERIOD_LABELS[item]}
                    </Button>
                  ))}
                </div>
              </div>

              {period === 'MONTHLY' && (
                <div className="space-y-1.5">
                  <Label htmlFor="resetDay">账单日</Label>
                  <Input
                    id="resetDay"
                    inputMode="numeric"
                    value={resetDay}
                    onChange={(event) => setResetDay(event.target.value.replace(/\D/g, ''))}
                    placeholder="1"
                  />
                  <p className="text-xs text-muted-foreground">
                    填运营商的账单日（1–28），用量口径才对得上
                  </p>
                </div>
              )}
            </>
          )}

          {error && <p className="text-xs text-destructive">{error}</p>}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button onClick={save} disabled={saving}>
            {saving && <Loader2 className="size-4 animate-spin" />}
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
