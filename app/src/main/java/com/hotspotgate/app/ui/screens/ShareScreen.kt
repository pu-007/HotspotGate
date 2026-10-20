package com.hotspotgate.app.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgIconButtonStyle
import com.hotspotgate.app.ui.components.HgSegmented
import com.hotspotgate.app.ui.components.HgSegmentedStyle
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgTheme

enum class ShareMode(val label: String) { Wifi("连 Wi-Fi"), Admin("打开后台") }

/**
 * 全屏扫码页。给别人看的，所以：码要大、屏幕要亮、字要少。
 *
 * 进来时把屏幕亮度临时拉满——对方的相机在暗屏上对焦很慢，走的时候再还回去。
 */
@Composable
fun ShareScreen(
    state: GateState,
    onClose: () -> Unit,
    onShareQr: (HotspotConfig) -> Unit,
    onCopy: (label: String, value: String) -> Unit,
    initialMode: ShareMode = ShareMode.Wifi,
) {
    val c = HgTheme.colors
    val config = state.config
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var revealed by remember { mutableStateOf(false) }
    val adminUrl = state.preferredWebUrl
    val ipUrl = state.status.webUrl(config.webPort)

    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val previous = window?.attributes?.screenBrightness
        window?.let {
            it.attributes = it.attributes.apply { screenBrightness = 1f }
        }
        onDispose {
            window?.let {
                it.attributes = it.attributes.apply {
                    screenBrightness = previous ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    val wifiPayload = remember(config.ssid, config.password, config.security) { config.toWifiQrPayload() }
    val payload = if (mode == ShareMode.Wifi) wifiPayload else adminUrl
    val bitmap = remember(payload) { payload?.let { QrCode.bitmap(it, 720) } }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.brand)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(c.glow.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.08f),
                        radius = size.width,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(0f, size.height),
                        radius = size.width * 0.9f,
                    )
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        HgIconButton(
            LucideIcons.Close,
            "关闭",
            onClick = onClose,
            style = HgIconButtonStyle.OnBrand,
            size = 40.dp,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp),
        )
        // 内容整体竖直居中：码放在屏幕正中，对方手机凑过来最顺手；屏幕矮的时候照样能滚
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 56.dp)) {
            val viewport = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = viewport)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {

            Text(
                text = if (mode == ShareMode.Wifi) "扫一扫，连上热点" else "扫一扫，打开后台",
                style = HgTheme.type.h1,
                color = c.onBrand,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (mode == ShareMode.Wifi) "iPhone 相机、安卓相机或微信扫一扫都可以" else "对方要先连上这个热点",
                style = HgTheme.type.callout,
                color = c.onBrand2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )

            HgSegmented(
                options = ShareMode.entries,
                selected = mode,
                onSelect = { mode = it },
                label = { it.label },
                style = HgSegmentedStyle.OnBrand,
                modifier = Modifier.padding(top = 22.dp).width(260.dp),
            )

            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 26.dp), contentAlignment = Alignment.Center) {
                val side = min(maxWidth * 0.86f, 330.dp)
                Box(
                    Modifier
                        .width(side)
                        .aspectRatio(1f)
                        .shadow(30.dp, RoundedCornerShape(30.dp), ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(RoundedCornerShape(30.dp))
                        .background(Color.White)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = bitmap,
                        transitionSpec = { (fadeIn(tween(260)) + scaleIn(initialScale = 0.94f)) togetherWith fadeOut(tween(160)) },
                        label = "qr",
                    ) { image ->
                        if (image != null) {
                            Image(
                                bitmap = image.asImageBitmap(),
                                contentDescription = if (mode == ShareMode.Wifi) "连接 ${config.ssid} 的二维码" else "后台地址二维码",
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(LucideIcons.WifiOff, contentDescription = null, tint = c.text3, modifier = Modifier.size(28.dp))
                                Text("热点开着才有后台地址", style = HgTheme.type.callout, color = c.text3)
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = mode,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                label = "share-details",
                modifier = Modifier.padding(top = 26.dp),
            ) { current ->
                when (current) {
                    ShareMode.Wifi -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(config.ssid, style = HgTheme.type.h2, color = c.onBrand, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (config.security.needsPassword) {
                            Row(
                                Modifier.padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = if (revealed) config.password else "密码 " + "•".repeat(10),
                                    style = if (revealed) HgTheme.type.mono.copy(fontSize = HgTheme.type.body.fontSize) else HgTheme.type.body,
                                    color = c.onBrand2,
                                )
                                HgIconButton(
                                    if (revealed) LucideIcons.EyeOff else LucideIcons.Eye,
                                    if (revealed) "隐藏密码" else "显示密码",
                                    onClick = { revealed = !revealed },
                                    style = HgIconButtonStyle.OnBrand,
                                    size = 32.dp,
                                    iconSize = 15.dp,
                                )
                            }
                        } else {
                            Text("开放网络，不需要密码", style = HgTheme.type.body, color = c.onBrand2, modifier = Modifier.padding(top = 6.dp))
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 22.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (config.security.needsPassword) {
                                HgButton(
                                    text = "复制密码",
                                    onClick = { onCopy("Wi-Fi 密码", config.password) },
                                    style = HgButtonStyle.OnBrandGhost,
                                    size = HgButtonSize.Large,
                                    icon = LucideIcons.Copy,
                                    modifier = Modifier.weight(1f),
                                    fill = true,
                                )
                            }
                            HgButton(
                                text = "分享图片",
                                onClick = { onShareQr(config) },
                                style = HgButtonStyle.OnBrand,
                                size = HgButtonSize.Large,
                                icon = LucideIcons.Share,
                                modifier = Modifier.weight(1f),
                                fill = true,
                            )
                        }
                    }

                    ShareMode.Admin -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            adminUrl?.removePrefix("http://") ?: "—",
                            style = HgTheme.type.h2,
                            color = c.onBrand,
                        )
                        if (ipUrl != null && ipUrl != adminUrl) {
                            Text(
                                "也可以用 ${ipUrl.removePrefix("http://")}",
                                style = HgTheme.type.callout,
                                color = c.onBrand2,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        HgButton(
                            text = "复制地址",
                            onClick = { adminUrl?.let { onCopy("后台地址", it) } },
                            style = HgButtonStyle.OnBrand,
                            size = HgButtonSize.Large,
                            icon = LucideIcons.Copy,
                            enabled = adminUrl != null,
                            fill = true,
                            modifier = Modifier.padding(top = 22.dp),
                        )
                    }
                }
            }
            Box(Modifier.height(24.dp))
            }
        }
    }
}
