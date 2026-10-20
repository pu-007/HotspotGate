import { useEffect, useState, type FormEvent } from 'react'
import { CircleAlert, LockKeyhole, ShieldCheck } from 'lucide-react'

import { LogoMark } from '@/components/Brand'
import { Button } from '@/components/ui/button'
import { Field, Input, PasswordInput } from '@/components/ui/input'
import { login } from '@/lib/api'

/**
 * 登录页。只在后台开了登录保护、且当前没有有效会话时出现。
 * 服务端刻意不区分「用户名错」和「密码错」，这里也就照实只说一句——分开提示等于白送攻击者一半答案。
 */
export function LoginPage({ onSuccess }: { onSuccess: () => void }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    document.title = '登录 · HotspotGate'
  }, [])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!username || !password) {
      setError('用户名和密码都要填')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await login(username, password)
      onSuccess()
    } catch (e) {
      setError(e instanceof Error ? e.message : '登录没成功，再试一次')
      setPassword('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-dvh items-center justify-center px-4 py-10 sm:px-6">
      <div className="hg-rise w-full max-w-[880px] overflow-hidden rounded-[28px] border bg-surface shadow-overlay sm:grid sm:grid-cols-[minmax(0,0.9fr)_minmax(0,1fr)]">
        {/* 品牌色块：全屏唯一的深色大块 */}
        <div className="relative isolate overflow-hidden bg-brand px-7 pb-8 pt-7 text-on-brand sm:flex sm:flex-col sm:justify-between sm:p-10">
          <span
            aria-hidden
            className="pointer-events-none absolute inset-0 -z-10 bg-[radial-gradient(circle_at_100%_0%,color-mix(in_oklab,var(--color-glow)_22%,transparent),transparent_70%)]"
          />
          <WaveDecoration />
          <div className="flex items-center gap-3">
            <LogoMark className="size-10 rounded-[12px] ring-1 ring-white/15" />
            <div>
              <p className="text-[17px] font-semibold tracking-[-0.01em]">HotspotGate</p>
              <p className="text-caption text-on-brand-2">热点网关后台</p>
            </div>
          </div>
          <div className="mt-10 sm:mt-0">
            <p className="text-[26px] font-semibold leading-[34px] tracking-[-0.02em] sm:text-[30px] sm:leading-10">
              这台手机的热点，
              <br />
              在这里看得一清二楚。
            </p>
            <p className="mt-3 max-w-[300px] text-callout text-on-brand-2">
              网速、设备、流量，登录后一眼看清。
            </p>
          </div>
          <p className="mt-8 hidden items-center gap-2 text-caption text-on-brand-2 sm:flex">
            <ShieldCheck className="size-4 shrink-0" />
            只在热点网段内可访问，不会暴露到公网
          </p>
        </div>

        <form onSubmit={submit} className="flex flex-col justify-center px-7 py-8 sm:px-10 sm:py-12" noValidate>
          <h1 className="text-h1 text-text">登录后台</h1>
          <p className="mt-1 text-callout text-text-3">用手机 App 里设好的账号密码登录</p>

          <div className="mt-7 space-y-4">
            <Field label="用户名">
              {({ id }) => (
                <Input
                  id={id}
                  value={username}
                  autoComplete="username"
                  autoCapitalize="off"
                  autoCorrect="off"
                  spellCheck={false}
                  autoFocus
                  onChange={(event) => setUsername(event.target.value)}
                />
              )}
            </Field>
            <Field label="密码">
              {({ id }) => (
                <PasswordInput
                  id={id}
                  value={password}
                  autoComplete="current-password"
                  onChange={(event) => setPassword(event.target.value)}
                />
              )}
            </Field>
          </div>

          {error && (
            <p
              role="alert"
              className="hg-collapse-in mt-4 flex items-start gap-2 rounded-block bg-danger-soft px-3 py-2.5 text-callout text-danger-text"
            >
              <CircleAlert className="mt-0.5 size-4 shrink-0" />
              {error}
            </p>
          )}

          <Button type="submit" variant="primary" size="lg" loading={busy} className="mt-6 h-11 w-full">
            登录
          </Button>

          <p className="mt-6 flex items-start gap-2 text-caption text-text-3">
            <LockKeyhole className="mt-px size-3.5 shrink-0" />
            忘了密码就在手机上的 HotspotGate 里重设一个，网页端改不了。
          </p>
        </form>
      </div>
    </div>
  )
}

/** 品牌色块右下角淡淡的几道波形，呼应英雄卡上的实时曲线。 */
function WaveDecoration() {
  return (
    <svg
      aria-hidden
      viewBox="0 0 400 160"
      preserveAspectRatio="none"
      className="pointer-events-none absolute inset-x-0 bottom-0 -z-10 h-32 w-full opacity-60 sm:h-44"
    >
      <defs>
        <linearGradient id="hg-login-wave" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#5EEAD4" stopOpacity="0.22" />
          <stop offset="100%" stopColor="#5EEAD4" stopOpacity="0" />
        </linearGradient>
      </defs>
      <path
        d="M0 112 C40 104 60 70 100 76 C140 82 150 118 190 112 C230 106 240 52 280 48 C320 44 340 92 400 84 L400 160 L0 160 Z"
        fill="url(#hg-login-wave)"
      />
      <path
        d="M0 112 C40 104 60 70 100 76 C140 82 150 118 190 112 C230 106 240 52 280 48 C320 44 340 92 400 84"
        fill="none"
        stroke="#5EEAD4"
        strokeOpacity="0.55"
        strokeWidth="2"
        vectorEffect="non-scaling-stroke"
      />
      <path
        d="M0 130 C50 126 80 104 120 108 C160 112 180 134 220 128 C260 122 280 96 320 98 C360 100 380 118 400 114"
        fill="none"
        stroke="#A8D9E0"
        strokeOpacity="0.25"
        strokeWidth="1.5"
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  )
}
