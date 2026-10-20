import { useCallback, useEffect, useState } from 'react'

import { GateProvider, useGate } from '@/app/gate'
import { ConfirmProvider } from '@/components/ui/dialog'
import { Banner } from '@/components/ui/feedback'
import { ToastProvider } from '@/components/ui/toast'
import { useHashRoute, type Route } from '@/hooks/useHashRoute'
import { AppShell } from '@/layout/AppShell'
import { fetchAuthRequired, fetchState, logout, UnauthorizedError } from '@/lib/api'
import { DeviceSheet } from '@/pages/DeviceSheet'
import { DevicesPage } from '@/pages/DevicesPage'
import { LoginPage } from '@/pages/LoginPage'
import { OverviewPage } from '@/pages/OverviewPage'
import { SettingsPage } from '@/pages/SettingsPage'
import { SimPage } from '@/pages/SimPage'
import { TrafficPage } from '@/pages/TrafficPage'

const TITLES: Record<Route, string> = {
  '/': '概览',
  '/devices': '设备',
  '/traffic': '流量',
  '/sim': 'SIM 卡',
  '/settings': '设置',
}

export default function App() {
  return (
    <ToastProvider>
      <ConfirmProvider>
        <Gate />
      </ConfirmProvider>
    </ToastProvider>
  )
}

/**
 * 认证门。
 *
 * checking 阶段什么都不画：先问后台开没开访问控制，开了就再探一次会话是否还有效。
 * 少了这一步，页面会先闪一下登录框再被面板顶掉——已经登录过的人每次刷新都看一眼登录页。
 */
function Gate() {
  const [gate, setGate] = useState<'checking' | 'login' | 'ready'>('checking')
  const [authRequired, setAuthRequired] = useState(false)

  useEffect(() => {
    let disposed = false
    void (async () => {
      try {
        const required = await fetchAuthRequired()
        if (disposed) return
        setAuthRequired(required)
        if (!required) {
          setGate('ready')
          return
        }
        // 开着访问控制：拉一次状态探会话，401 就是要登录
        await fetchState()
        if (!disposed) setGate('ready')
      } catch (e) {
        if (disposed) return
        // 除了 401 之外的错误（比如后台还没起来）不该把人挡在登录页，
        // 让面板自己去显示「连接不上后台」更准确
        setGate(e instanceof UnauthorizedError ? 'login' : 'ready')
        if (e instanceof UnauthorizedError) setAuthRequired(true)
      }
    })()
    return () => {
      disposed = true
    }
  }, [])

  const toLogin = useCallback(() => setGate('login'), [])
  const signOut = useCallback(async () => {
    // 服务端作废失败也照样回登录页：本地已经不该再显示数据了
    await logout().catch(() => undefined)
    setGate('login')
  }, [])

  const [deviceKey, setDeviceKey] = useState<string | null>(null)
  const closeDevice = useCallback(() => setDeviceKey(null), [])

  if (gate === 'checking') return null

  if (gate === 'login') {
    return (
      <LoginPage
        onSuccess={() => {
          setAuthRequired(true)
          setGate('ready')
        }}
      />
    )
  }

  return (
    <GateProvider
      authEnabled={authRequired}
      onUnauthorized={toLogin}
      onSignOut={signOut}
      onOpenDevice={setDeviceKey}
    >
      <Dashboard />
      <DeviceSheet deviceKey={deviceKey} onClose={closeDevice} />
    </GateProvider>
  )
}

function Dashboard() {
  const route = useHashRoute()
  const { state, error } = useGate()

  useEffect(() => {
    document.title = `${TITLES[route]} · HotspotGate`
    window.scrollTo({ top: 0 })
  }, [route])

  return (
    <AppShell route={route}>
      {/* 有数据但连接断了（比如热点在重启）：顶部一条提示，页面照常显示最后一帧 */}
      {state && error && (
        <Banner
          tone="warning"
          title="和手机的连接断了，正在重连"
          description="热点重启或者信号不好时会这样，连回来后数据会自动更新。"
          className="hg-rise mb-4"
        />
      )}
      <div key={route} className="hg-page">
        {route === '/' && <OverviewPage />}
        {route === '/devices' && <DevicesPage />}
        {route === '/traffic' && <TrafficPage />}
        {route === '/sim' && <SimPage />}
        {route === '/settings' && <SettingsPage />}
      </div>
    </AppShell>
  )
}
