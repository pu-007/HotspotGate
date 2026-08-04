import { useState } from 'react'
import { Loader2 } from 'lucide-react'

import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { formatBytes, formatDateTime } from '@/lib/format'
import { resetQuota, restoreMobileData, type QuotaInfo } from '@/lib/api'
import { cn } from '@/lib/utils'

interface Props {
  quota: QuotaInfo | null
  onChanged: () => void
}

/** 流量配额卡片：进度、剩余量、熔断状态与恢复操作。 */
export function QuotaCard({ quota, onChanged }: Props) {
  const [busy, setBusy] = useState<'reset' | 'restore' | null>(null)
  const [error, setError] = useState<string | null>(null)

  if (!quota?.enabled) return null

  const run = async (action: 'reset' | 'restore') => {
    setBusy(action)
    setError(null)
    try {
      await (action === 'reset' ? resetQuota() : restoreMobileData())
      onChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : '操作失败')
    } finally {
      setBusy(null)
    }
  }

  const ratio = Math.min(1, Math.max(0, quota.usedRatio))
  // 用满八成开始提醒，超了转红
  const tone = quota.breached ? 'danger' : ratio >= 0.8 ? 'warning' : 'normal'

  return (
    <Card>
      <CardHeader>
        <CardTitle>流量配额</CardTitle>
        <CardDescription>
          {quota.periodEndAt > 0
            ? `本周期 ${formatDateTime(quota.periodStartAt)} 起，到 ${formatDateTime(quota.periodEndAt)}`
            : `本周期 ${formatDateTime(quota.periodStartAt)} 起，需手动重置`}
        </CardDescription>
      </CardHeader>

      <CardContent className="space-y-4">
        {quota.breached && (
          <Alert variant="danger">
            <AlertTitle>已达上限，移动数据已关闭</AlertTitle>
            <AlertDescription>
              热点还开着，设备仍在局域网内，但没有外网。触发于 {formatDateTime(quota.breachedAt)}。
            </AlertDescription>
          </Alert>
        )}

        <div className="space-y-2">
          <div className="flex items-baseline justify-between gap-3">
            <span className="text-xl font-semibold tracking-tight tabular">
              {formatBytes(quota.consumedBytes)}
            </span>
            <span className="text-xs text-muted-foreground">
              上限 {formatBytes(quota.limitBytes)} · 剩余 {formatBytes(quota.remainingBytes)}
            </span>
          </div>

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
        </div>

        {error && <p className="text-xs text-destructive">{error}</p>}

        <div className="flex flex-wrap gap-2">
          {quota.breached && (
            <Button variant="outline" size="sm" onClick={() => run('restore')} disabled={busy !== null}>
              {busy === 'restore' && <Loader2 className="size-4 animate-spin" />}
              恢复移动数据
            </Button>
          )}
          <Button variant="outline" size="sm" onClick={() => run('reset')} disabled={busy !== null}>
            {busy === 'reset' && <Loader2 className="size-4 animate-spin" />}
            重置本周期用量
          </Button>
        </div>
      </CardContent>
    </Card>
  )
}
