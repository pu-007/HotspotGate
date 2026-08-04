import { useState, type FormEvent } from 'react'
import { Loader2, Lock, Wifi } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { login } from '@/lib/api'

interface Props {
  onSuccess: () => void
}

/**
 * 登录页。
 *
 * 只在后台开了访问控制、且当前没有有效会话时出现。
 * 服务端刻意不区分「用户名错」和「密码错」，这里也就照实只说一句
 * ——分开提示等于白送攻击者一半答案。
 */
export function LoginScreen({ onSuccess }: Props) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!username || !password) {
      setError('请输入用户名和密码')
      return
    }

    setBusy(true)
    setError(null)
    try {
      await login(username, password)
      onSuccess()
    } catch (e) {
      setError(e instanceof Error ? e.message : '登录失败')
      setPassword('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-[70vh] items-center justify-center px-4">
      <Card className="hg-enter w-full max-w-sm">
        <CardContent className="p-6">
          <div className="flex items-center gap-3">
            <div className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-foreground text-background">
              <Wifi className="size-5" />
            </div>
            <div>
              <p className="text-sm font-medium">HotspotGate</p>
              <p className="text-xs text-muted-foreground">热点门 · 局域网状态面板</p>
            </div>
          </div>

          <form onSubmit={submit} className="mt-6 space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="username">用户名</Label>
              <Input
                id="username"
                value={username}
                autoComplete="username"
                autoFocus
                onChange={(event) => setUsername(event.target.value)}
              />
            </div>

            <div className="space-y-1.5">
              <Label htmlFor="password">密码</Label>
              <Input
                id="password"
                type="password"
                value={password}
                autoComplete="current-password"
                onChange={(event) => setPassword(event.target.value)}
              />
            </div>

            {error && <p className="text-xs text-destructive">{error}</p>}

            <Button type="submit" className="w-full" disabled={busy}>
              {busy && <Loader2 className="size-4 animate-spin" />}
              登录
            </Button>
          </form>

          <p className="mt-5 flex items-start gap-1.5 text-xs text-muted-foreground">
            <Lock className="mt-0.5 size-3 shrink-0" />
            账号在手机上的 HotspotGate 应用里设置。忘了密码就在那里重设一个。
          </p>
        </CardContent>
      </Card>
    </div>
  )
}
