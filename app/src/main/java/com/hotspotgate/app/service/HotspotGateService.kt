package com.hotspotgate.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.hotspot.HotspotController
import com.hotspotgate.app.hotspot.HotspotManager
import com.hotspotgate.app.web.WebServerController
import kotlinx.coroutines.launch

/**
 * 常驻前台服务：负责保活热点、轮询状态、维护通知栏和局域网 Web 后台。
 */
class HotspotGateService : LifecycleService() {

    private lateinit var webServer: WebServerController

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
        HotspotManager.initialize(this, lifecycleScope)
        HotspotManager.markServiceStarted()
        webServer = WebServerController(applicationContext)
        HotspotManager.registerWebSessionRevoker { webServer.revokeAllSessions() }

        // 必须在 onCreate 里尽快进前台，否则 Android 会以 ANR 方式杀掉服务。
        startForegroundCompat()

        HotspotManager.startMonitoring()
        observeState()

        lifecycleScope.launch {
            SelfProtection.apply(applicationContext)
            autoEnableIfConfigured()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_ENABLE_HOTSPOT -> lifecycleScope.launch { HotspotManager.enableHotspot() }
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        // 被系统回收后自动重建，配合 BootReceiver 覆盖「服务被杀」的场景（F-03）。
        return START_STICKY
    }

    override fun onDestroy() {
        webServer.stop()
        HotspotManager.stopMonitoring()
        lifecycleScope.launch { RootShell.shutdown() }
        super.onDestroy()
    }

    /** 跟随状态变化刷新通知，并让 Web 服务跟着热点起落。 */
    private fun observeState() {
        lifecycleScope.launch {
            // StateFlow 自带去重，不需要再套 distinctUntilChanged。
            HotspotManager.state.collect { state ->
                NotificationHelper.notify(this@HotspotGateService, state)
                webServer.syncWith(state)
            }
        }
    }

    /** 开机或服务重建后，按配置自动把热点拉起来（F-02）。 */
    private suspend fun autoEnableIfConfigured() {
        val config = HotspotManager.currentConfig()
        if (!config.autoEnableHotspot) return
        if (!config.desiredHotspotOn) {
            Logx.i("上次由用户主动关闭热点，跳过自动开启")
            return
        }
        // 得实际探一次网卡，不能看 state：服务刚起来时采样循环还没跑完第一轮，
        // state 里的 enabled 是初始值 false。照那个判断，App 每次更新、服务每次被系统重建，
        // 都会对一个开得好好的热点再执行一遍 start-softap，连着的设备平白掉线一次。
        val hint = config.lastApInterface.takeIf { it.isNotBlank() }
        if (HotspotController.readApAddress(hint) != null) return

        Logx.i("自动开启热点")
        HotspotManager.enableHotspot(markDesired = false)
    }

    /**
     * 进前台。
     *
     * 服务类型常量必须写在这里、不能抽成同名的顶层属性——`Service` 自己就有一个
     * `foregroundServiceType` 成员，会把顶层属性静默遮蔽掉，结果传进去的是 0，
     * targetSdk 36 上会直接抛 InvalidForegroundServiceTypeException。
     */
    private fun startForegroundCompat() {
        val notification = NotificationHelper.build(this, HotspotManager.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationHelper.NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val ACTION_ENABLE_HOTSPOT = "com.hotspotgate.app.ENABLE_HOTSPOT"
        const val ACTION_STOP_SERVICE = "com.hotspotgate.app.STOP_SERVICE"

        /** 从任意位置安全地拉起服务。 */
        fun start(context: Context) {
            val intent = Intent(context, HotspotGateService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { Logx.e("启动前台服务失败", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, HotspotGateService::class.java))
        }

        /** 服务是否正在运行。用于界面上判断是否需要拉起。 */
        @Suppress("DEPRECATION")
        fun isRunning(context: Context): Boolean {
            val manager = context.getSystemService(android.app.ActivityManager::class.java)
                ?: return false
            return manager.getRunningServices(Int.MAX_VALUE).any {
                it.service.className == HotspotGateService::class.java.name
            }
        }
    }
}
