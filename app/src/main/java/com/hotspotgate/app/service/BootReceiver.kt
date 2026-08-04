package com.hotspotgate.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 开机/应用更新后拉起常驻服务（需求 F-01）。
 *
 * 注意这里读的是 DataStore，位于凭据加密存储中，所以只处理解锁后的 BOOT_COMPLETED，
 * 不处理 LOCKED_BOOT_COMPLETED。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in HANDLED_ACTIONS) return

        Logx.i("收到广播 $action，准备启动服务")
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = SettingsRepository(appContext).current()
                if (config.autoStartOnBoot) {
                    HotspotGateService.start(appContext)
                } else {
                    Logx.i("开机自启已被用户关闭，跳过")
                }
            } catch (e: Exception) {
                Logx.e("开机启动服务失败", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
        )
    }
}
