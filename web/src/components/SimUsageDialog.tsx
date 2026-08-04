import { useEffect, useState } from 'react'
import { Loader2 } from 'lucide-react'

import { Alert, AlertDescription } from '@/components/ui/alert'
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
import { setSimUsage, type SimInfo } from '@/lib/api'
import { formatBytes } from '@/lib/format'

const GB = 1024 * 1024 * 1024

interface Props {
  sim: SimInfo | null
  onClose: () => void
  onSaved: () => void
}

/**
 * 校准已用量。
 *
 * 两个用途：一是应用往往装得比卡开通晚，之前用掉的流量它无从得知，
 * 得能照着运营商 App 的数字填进来；二是清零——填 0 保存即可。
 *
 * 清零没有做成卡片上一点就生效的按钮：那是不可逆操作，
 * 「填数字 → 点保存」本身就构成了确认，比再套一层确认框自然。
 */
export function SimUsageDialog({ sim, onClose, onSaved }: Props) {
  const [value, setValue] = useState('0')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!sim) return
    setValue((sim.consumedBytes / GB).toFixed(3))
    setError(null)
  }, [sim])

  const parsed = Number(value)
  const invalid = !Number.isFinite(parsed) || parsed < 0
  const changed = sim ? Math.round(parsed * GB) !== sim.consumedBytes : false

  const save = async () => {
    if (!sim || invalid) return
    setSaving(true)
    setError(null)
    try {
      await setSimUsage(sim.subId, Math.round(parsed * GB))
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
          <DialogTitle>调整已用量</DialogTitle>
          <DialogDescription>
            {sim?.carrierName} · 当前记录 {sim ? formatBytes(sim.consumedBytes) : '—'}
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4 py-2">
          <Alert>
            <AlertDescription>
              应用只能统计到它自己运行之后的流量。照着运营商 App 里的实际用量填进来，
              配额才算得准。
            </AlertDescription>
          </Alert>

          <div className="space-y-1.5">
            <Label htmlFor="usage">已用量（GB）</Label>
            <div className="flex gap-2">
              <Input
                id="usage"
                inputMode="decimal"
                value={value}
                onChange={(event) => setValue(event.target.value.replace(/[^\d.]/g, ''))}
                placeholder="0"
              />
              <Button variant="outline" onClick={() => setValue('0')} disabled={saving}>
                清零
              </Button>
            </div>
            {!invalid && (
              <p className="text-xs text-muted-foreground">
                将记为 {formatBytes(Math.round(parsed * GB))}
                {sim?.quotaEnabled && sim.limitBytes > 0 && (
                  <> · 上限 {formatBytes(sim.limitBytes)}</>
                )}
              </p>
            )}
            {invalid && <p className="text-xs text-destructive">请填写一个不小于 0 的数字</p>}
          </div>

          {sim?.breached && !invalid && Math.round(parsed * GB) < sim.limitBytes && (
            <Alert variant="success">
              <AlertDescription>
                改到额度以下后，这张卡的移动数据会自动恢复。
              </AlertDescription>
            </Alert>
          )}

          {error && <p className="text-xs text-destructive">{error}</p>}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button onClick={save} disabled={saving || invalid || !changed}>
            {saving && <Loader2 className="size-4 animate-spin" />}
            保存
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
