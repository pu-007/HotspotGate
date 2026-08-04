package com.hotspotgate.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.service.HotspotGateService
import com.hotspotgate.app.ui.HotspotGateAppScreen
import com.hotspotgate.app.ui.theme.HotspotGateTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Logx.w("用户拒绝了通知权限，常驻通知将不可见（服务仍会运行）")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 界面是近白底，状态栏/导航栏图标必须走深色，否则在浅色背景上根本看不见。
        val barStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)

        requestNotificationPermissionIfNeeded()
        // 界面打开即确保常驻服务在跑，服务被杀后从图标进来也能恢复。
        HotspotGateService.start(this)

        setContent {
            HotspotGateTheme {
                HotspotGateAppScreen(
                    versionName = versionName(),
                    onCopyConnectionInfo = ::copyConnectionInfo,
                    onShareQr = ::shareQrCode,
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** 复制文本形式的连接信息（需求 F-23）。 */
    private fun copyConnectionInfo(config: HotspotConfig, webUrl: String?) {
        val text = buildString {
            appendLine("Wi-Fi：${config.ssid}")
            if (config.security.needsPassword) {
                appendLine("密码：${config.password}")
            } else {
                appendLine("密码：无需密码")
            }
            appendLine("加密：${config.security.label}")
            if (webUrl != null) append("后台：$webUrl")
        }.trim()

        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("HotspotGate", text))
    }

    /** 把二维码存成临时文件并走系统分享（需求 F-23）。 */
    private fun shareQrCode(config: HotspotConfig) {
        val png = QrCode.png(config.toWifiQrPayload(), 900) ?: return
        runCatching {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "hotspotgate-qr.png")
            file.writeBytes(png)

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "扫码连接 Wi-Fi：${config.ssid}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享二维码"))
        }.onFailure { Logx.w("分享二维码失败", it) }
    }

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
    }.getOrDefault("1.0")
}
