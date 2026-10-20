package com.hotspotgate.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
            .setContentTitle(titleText(state))
            .setContentText(summaryText(state))
            .setColor(BRAND_COLOR)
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

    private fun titleText(state: GateState): String {
        val status = state.status
        return when {
            !status.rootAvailable -> "HotspotGate 需要 root 权限"
            status.busy -> "正在切换热点…"
            status.enabled -> "${state.config.ssid} · ${status.clientCount} 台设备在线"
            else -> "热点已关闭"
        }
    }

    /**
     * 通知正文，形如 `后台 gate.lan:8080`。
     *
     * 只放后台地址这一件事：设备数已经在标题里，网速这种一直在变的读数放进来，
     * 通知就得两秒更新一次，白白耗电，还会在通知栏里不停闪。
     */
    private fun summaryText(state: GateState): String {
        val status = state.status
        if (!status.rootAvailable) return "点开查看处理办法"
        if (status.busy) return "稍等几秒"
        if (!status.enabled) {
            return status.error?.let { it.take(80) } ?: "点按开启，或打开 App 查看"
        }
        val url = state.preferredWebUrl?.removePrefix("http://") ?: return "后台正在启动"
        return "后台 $url"
    }

    /** 上一次发出去的内容。没变就不重发，免得每轮采样都去敲一次 NotificationManager。 */
    @Volatile
    private var lastPosted: String? = null

    fun notify(context: Context, state: GateState) {
        val signature = "${titleText(state)}|${summaryText(state)}|${state.status.enabled}"
        if (signature == lastPosted) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, build(context, state)) }
            .onSuccess { lastPosted = signature }
    }

    /** 通知图标的强调色，和 App 的品牌深青一致。 */
    private const val BRAND_COLOR = 0xFF0B3D4A.toInt()
}
