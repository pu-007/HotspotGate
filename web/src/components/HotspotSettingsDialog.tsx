import { useEffect, useState } from 'react'
import { Eye, EyeOff, Loader2 } from 'lucide-react'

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
import { updateHotspotConfig, type HotspotInfo } from '@/lib/api'

/** `-b` 参数的取值，跟 Kotlin 的 Band.cmdValue 一一对应。 */
const BANDS = [
  { value: '5', label: '5 GHz', hint: '更快，默认' },
  { value: '2', label: '2.4 GHz', hint: '穿墙更好' },
  { value: 'any', label: '自动', hint: '交给系统挑' },
]

const SECURITIES = [
  { value: 'WPA2', label: 'WPA2' },
  { value: 'WPA3_TRANSITION', label: 'WPA2/WPA3' },
  { value: 'WPA3', label: 'WPA3' },
  { value: 'OPEN', label: '开放' },
]

interface Props {
  open: boolean
  hotspot: HotspotInfo
  onClose: () => void
  onSaved: () => void
}

/**
 * 热点设置。
 *
 * 密码框是**只写**的：页面上不显示当前密码，留空就是不改。
 * Web 后台没有登录，谁连上热点都能打开它，把密码明文渲染出来
 * 等于让所有客人拿到一把永久钥匙——而他们本来只该有这一次的连接权。
 *
 * 保存即重开热点，所以确认这一步做在这里（弹窗里写明后果 + 按钮文案就是后果本身），
 * 而不是保存完再弹一个「你确定吗」。
 */
export function HotspotSettingsDialog({ open, hotspot, onClose, onSaved }: Props) {
  const [ssid, setSsid] = useState(hotspot.ssid)
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [band, setBand] = useState(hotspot.bandValue)
  const [security, setSecurity] = useState(hotspot.securityValue)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!open) return
    setSsid(hotspot.ssid)
    setPassword('')
    setShowPassword(false)
    setBand(hotspot.bandValue)
    setSecurity(hotspot.securityValue)
    setError(null)
  }, [open, hotspot.ssid, hotspot.bandValue, hotspot.securityValue])

  const needsPassword = security !== 'OPEN'
  const changed =
    ssid !== hotspot.ssid ||
    password.length > 0 ||
    band !== hotspot.bandValue ||
    security !== hotspot.securityValue

  const save = async () => {
    if (!ssid.trim()) {
      setError('网络名称不能为空')
      return
    }
    if (needsPassword && password.length > 0 && password.length < 8) {
      setError('密码至少 8 位')
      return
    }

    setSaving(true)
    setError(null)
    try {
      await updateHotspotConfig({
        ssid: ssid.trim(),
        // 留空不传，后端就沿用当前密码
        password: password.length > 0 ? password : undefined,
        band,
        security,
      })
      onSaved()
      onClose()
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存失败')
      setSaving(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={(next) => !next && !saving && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>热点设置</DialogTitle>
          <DialogDescription>改动会重开热点，所有设备断开后自动重连</DialogDescription>
        </DialogHeader>

        <div className="space-y-4 py-2">
          <div className="space-y-1.5">
            <Label htmlFor="ssid">网络名称</Label>
            <Input
              id="ssid"
              value={ssid}
              onChange={(event) => setSsid(event.target.value)}
              placeholder="HotspotGate"
            />
          </div>

          {needsPassword && (
            <div className="space-y-1.5">
              <Label htmlFor="password">密码</Label>
              <div className="relative">
                <Input
                  id="password"
                  type={showPassword ? 'text' : 'password'}
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  placeholder="留空则不修改"
                  className="pr-10"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword(!showPassword)}
                  className="absolute right-0 top-0 flex h-full w-10 items-center justify-center text-muted-foreground transition-colors hover:text-foreground"
                  aria-label={showPassword ? '隐藏密码' : '显示密码'}
                >
                  {showPassword ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
                </button>
              </div>
              <p className="text-xs text-muted-foreground">
                页面不显示当前密码，留空保存即保持不变
              </p>
            </div>
          )}

          <div className="space-y-1.5">
            <Label>频段</Label>
            <div className="flex flex-wrap gap-1.5">
              {BANDS.map((item) => (
                <Button
                  key={item.value}
                  size="sm"
                  variant={item.value === band ? 'secondary' : 'ghost'}
                  onClick={() => setBand(item.value)}
                >
                  {item.label}
                  <span className="ml-1 text-xs font-normal opacity-60">{item.hint}</span>
                </Button>
              ))}
            </div>
          </div>

          <div className="space-y-1.5">
            <Label>加密方式</Label>
            <div className="flex flex-wrap gap-1.5">
              {SECURITIES.map((item) => (
                <Button
                  key={item.value}
                  size="sm"
                  variant={item.value === security ? 'secondary' : 'ghost'}
                  onClick={() => setSecurity(item.value)}
                >
                  {item.label}
                </Button>
              ))}
            </div>
            {security === 'OPEN' && (
              <p className="text-xs text-destructive">
                开放网络任何人都能连上，也能打开这个后台页面
              </p>
            )}
          </div>

          {changed && (
            <Alert>
              <AlertDescription>
                保存后热点会重开，这个页面会短暂打不开——设备重连上就恢复了。
              </AlertDescription>
            </Alert>
          )}

          {error && <p className="text-xs text-destructive">{error}</p>}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saving}>
            取消
          </Button>
          <Button onClick={save} disabled={saving || !changed}>
            {saving && <Loader2 className="size-4 animate-spin" />}
            保存并重开热点
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
