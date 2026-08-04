package com.hotspotgate.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hotspotgate.app.MainActivity
import com.hotspotgate.app.R
import com.hotspotgate.app.data.GateState

/** 常驻通知的构造与更新。 */
object NotificationHelper {

    const val CHANNEL_ID = "hotspotgate_status"
    const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "热点状态",
            // 常驻通知不该发出声音或弹出横幅，用 LOW 让它安静待在栏里。
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "显示热点开关状态、连接设备数与 Web 后台地址"
            setShowBadge(false)
            enableVibration(false)
            enableLights(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun build(context: Context, state: GateState): Notification {
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("HotspotGate 运行中")
            .setContentText(summaryText(state))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (!state.status.enabled) {
            // 只提供「开启」快捷操作。关闭热点必须回到 App 里二次确认（F-14）。
            val enableIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, HotspotGateService::class.java)
                    .setAction(HotspotGateService.ACTION_ENABLE_HOTSPOT),
                PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "开启热点", enableIntent)
        }

        return builder.build()
    }

    /** 通知正文，形如 `热点已开 · 3 台设备 · http://192.168.43.1:8080`。 */
    private fun summaryText(state: GateState): String {
        val status = state.status
        if (!status.rootAvailable) return "未获得 root 权限 · 点击查看处理办法"
        if (status.busy) return "正在切换热点状态…"
        if (!status.enabled) {
            return status.error?.let { "热点未开启 · $it".take(80) } ?: "热点未开启 · 点击打开应用"
        }

        return buildString {
            append("热点已开")
            append(" · ")
            append("${status.clientCount} 台设备")
            status.webUrl(state.config.webPort)?.let {
                append(" · ")
                append(it)
            }
        }
    }

    fun notify(context: Context, state: GateState) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, build(context, state)) }
    }
}
