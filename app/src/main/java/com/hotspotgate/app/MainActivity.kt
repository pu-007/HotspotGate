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
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.ThemeMode
import com.hotspotgate.app.hotspot.HotspotManager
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
        // 系统栏透明、内容铺满；图标深浅由主题按当前配色去设（见 HotspotGateTheme）
        val barStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        super.onCreate(savedInstanceState)

        requestNotificationPermissionIfNeeded()
        // 界面打开即确保常驻服务在跑，服务被杀后从图标进来也能恢复。
        HotspotGateService.start(this)

        setContent {
            // 外观直接订阅配置：服务还没起来时也读得到，打开 App 不会先闪一下默认配色
            val config by HotspotManager.configFlow.collectAsStateWithLifecycle(initialValue = null)
            HotspotGateTheme(mode = config?.themeMode ?: ThemeMode.SYSTEM) {
                HotspotGateAppScreen(
                    versionName = versionName(),
                    onCopy = ::copyText,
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

    private fun copyText(label: String, value: String) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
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
        packageManager.getPackageInfo(packageName, 0).versionName ?: "—"
    }.getOrDefault("—")
}
