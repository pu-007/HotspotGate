package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.core.formatDuration
import com.hotspotgate.app.core.formatRate
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotStatus
import com.hotspotgate.app.ui.components.HgAlert
import com.hotspotgate.app.ui.components.HgBadge
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonVariant
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgCardHeader
import com.hotspotgate.app.ui.components.HgInfoRow
import com.hotspotgate.app.ui.components.HgMetric
import com.hotspotgate.app.ui.components.HgSeparator
import com.hotspotgate.app.ui.components.HgStatusPill
import com.hotspotgate.app.ui.components.HgTone
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.delay

@Composable
fun OverviewScreen(
    state: GateState,
    onEnable: () -> Unit,
    onRequestDisable: () -> Unit,
    onRetryRoot: () -> Unit,
    onDismissError: () -> Unit,
    onCopyConnectionInfo: () -> Unit,
    onShareQr: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = state.status
    val config = state.config

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!status.rootAvailable) {
            item {
                HgAlert(
                    title = "没有 root 权限",
                    message = "HotspotGate 需要 root 才能开关系统热点。请在 Magisk 中授权本应用后重试。",
                    tone = HgTone.Warning,
                    actionText = "重试",
                    onAction = onRetryRoot,
                )
            }
        }

        // 没有 root 时，任何操作失败都是同一个原因，上面那条提示已经说清楚了，
        // 这里再报一次只会变成两条内容重复的横幅。
        if (status.rootAvailable) {
            status.error?.let { error ->
                item {
                    HgAlert(
                        title = "热点出了点问题",
                        message = error,
                        tone = HgTone.Danger,
                        actionText = "知道了",
                        onAction = onDismissError,
                    )
                }
            }
        }

        state.webServerError?.let { error ->
            item {
                HgAlert(
                    title = "Web 后台未启动",
                    message = error,
                    tone = HgTone.Warning,
                )
            }
        }

        item { HotspotSwitchCard(state, onEnable, onRequestDisable) }

        if (status.enabled) {
            item { QrCard(state, onCopyConnectionInfo, onShareQr) }
            item { NetworkCard(state) }
        }

        item { TrafficCard(state) }

        if (!status.enabled) {
            item {
                Text(
                    text = "热点关闭时，扫码入网与 Web 后台都不可用。",
                    style = HgTheme.typography.caption,
                    color = HgTheme.colors.mutedForeground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }

        // 让底部留白，滚到底时不会贴着导航栏
        item { Box(Modifier.size(4.dp)) }
    }
}

@Composable
private fun HotspotSwitchCard(
    state: GateState,
    onEnable: () -> Unit,
    onRequestDisable: () -> Unit,
) {
    val status = state.status
    val colors = HgTheme.colors

    HgCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = state.config.ssid,
                    style = HgTheme.typography.title,
                    color = colors.foreground,
                )
                HgStatusPill(
                    text = when {
                        status.busy -> "正在切换…"
                        status.enabled -> "运行中 · ${status.clientCount} 台设备"
                        else -> "已关闭"
                    },
                    tone = when {
                        status.busy -> HgTone.Warning
                        status.enabled -> HgTone.Success
                        else -> HgTone.Neutral
                    },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (status.enabled) {
                HgButton(
                    text = "关闭热点",
                    onClick = onRequestDisable,
                    variant = HgButtonVariant.Outline,
                    enabled = !status.busy,
                    modifier = Modifier.weight(1f),
                    fillMaxWidth = true,
                )
            } else {
                HgButton(
                    text = "开启热点",
                    onClick = onEnable,
                    enabled = status.rootAvailable && !status.busy,
                    loading = status.busy,
                    modifier = Modifier.weight(1f),
                    fillMaxWidth = true,
                )
            }
        }
    }
}

@Composable
private fun QrCard(
    state: GateState,
    onCopyConnectionInfo: () -> Unit,
    onShareQr: () -> Unit,
) {
    val config = state.config
    var passwordRevealed by remember { mutableStateOf(false) }
    val colors = HgTheme.colors

    // 二维码只在 SSID/密码/加密方式变化时重算
    val payload = remember(config.ssid, config.password, config.security) {
        config.toWifiQrPayload()
    }
    val bitmap = remember(payload) { QrCode.bitmap(payload, 720) }

    HgCard {
        HgCardHeader(
            title = "扫码连接",
            description = "iPhone 相机或 Android 系统扫码即可加入",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "连接 ${config.ssid} 的二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .aspectRatio(1f)
                        .clip(HgRadius.xl)
                        .background(colors.card)
                        .border(1.dp, colors.border, HgRadius.xl)
                        .padding(12.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .aspectRatio(1f)
                        .clip(HgRadius.xl)
                        .background(colors.muted),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = LucideIcons.QrCode,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(top = 14.dp)) {
            HgInfoRow(label = "网络名称", value = config.ssid)
            HgSeparator()
            HgInfoRow(
                label = "密码",
                value = if (config.security.needsPassword) {
                    if (passwordRevealed) config.password else "•".repeat(config.password.length.coerceAtMost(12))
                } else {
                    "无需密码"
                },
                mono = passwordRevealed,
                trailing = if (config.security.needsPassword) {
                    {
                        HgButton(
                            text = if (passwordRevealed) "隐藏" else "显示",
                            onClick = { passwordRevealed = !passwordRevealed },
                            variant = HgButtonVariant.Ghost,
                            size = HgButtonSize.Small,
                        )
                    }
                } else {
                    null
                },
            )
            HgSeparator()
            HgInfoRow(label = "加密方式", value = config.security.label)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HgButton(
                text = "复制信息",
                onClick = onCopyConnectionInfo,
                variant = HgButtonVariant.Outline,
                size = HgButtonSize.Small,
                modifier = Modifier.weight(1f),
                fillMaxWidth = true,
                leadingIcon = {
                    Icon(
                        imageVector = LucideIcons.Copy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
            )
            HgButton(
                text = "分享二维码",
                onClick = onShareQr,
                variant = HgButtonVariant.Outline,
                size = HgButtonSize.Small,
                modifier = Modifier.weight(1f),
                fillMaxWidth = true,
                leadingIcon = {
                    Icon(
                        imageVector = LucideIcons.Share,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun NetworkCard(state: GateState) {
    val status = state.status
    val webUrl = status.webUrl(state.config.webPort)

    HgCard {
        HgCardHeader(
            title = "局域网入口",
            description = "连上热点的设备可以在浏览器里打开",
            trailing = {
                HgBadge(
                    text = if (state.webServerRunning) "在线" else "未启动",
                    tone = if (state.webServerRunning) HgTone.Success else HgTone.Warning,
                )
            },
        )

        Column(modifier = Modifier.padding(top = 12.dp)) {
            HgInfoRow(label = "网关地址", value = status.gatewayIpv4 ?: "—", mono = true)
            HgSeparator()
            HgInfoRow(label = "Web 后台", value = webUrl ?: "—", mono = true)
            HgSeparator()
            HgInfoRow(label = "AP 网卡", value = status.interfaceName ?: "—", mono = true)
        }
    }
}

/**
 * 概览的核心读数卡：流量消耗、设备数、实时网速、运行时长。
 *
 * 累计流量合并成一个总数——普通用户脑子里没有上下行的概念，拆成两栏只会让人多做一次加法。
 * 但**实时网速要分开**：下载多快、上传占了多少带宽，这两件事人是分得清也真的关心的。
 *
 * 四项排成 2×2 而不是挤在一行：手机上一行塞四个读数，每个都只剩下不到一指宽。
 */
@Composable
private fun TrafficCard(state: GateState) {
    val traffic = state.traffic
    val colors = HgTheme.colors
    val uptime = rememberUptime(state.status)

    HgCard {
        HgCardHeader(title = "本次热点", description = "流量自热点开启起累计")

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HgMetric(
                    label = "流量消耗",
                    value = formatBytes(traffic.totalRx + traffic.totalTx),
                    modifier = Modifier.weight(1f),
                )
                HgMetric(
                    label = "连接设备",
                    value = "${state.status.clientCount}",
                    unit = "台",
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "实时网速",
                        style = HgTheme.typography.caption,
                        color = colors.mutedForeground,
                    )
                    RateLine(prefix = "↓", value = formatRate(traffic.rxRate), emphasized = true)
                    RateLine(prefix = "↑", value = formatRate(traffic.txRate), emphasized = false)
                }
                HgMetric(
                    label = "运行时长",
                    value = if (uptime > 0) formatDuration(uptime) else "—",
                    caption = "服务已连续运行",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 每秒自己往前走的运行时长。
 *
 * 状态几秒才刷一次，直接把 `status.uptimeMs` 渲染出来，秒数就会卡着三秒跳一格。
 * 这里按秒重新读一次——`uptimeMs` 是算出来的，读一次就是一次当下的值。
 */
@Composable
private fun rememberUptime(status: HotspotStatus): Long {
    var value by remember { mutableLongStateOf(status.uptimeMs) }
    LaunchedEffect(status.serviceStartedElapsed) {
        while (true) {
            value = status.uptimeMs
            delay(1_000)
        }
    }
    return value
}

/** 一行网速读数。下行是大多数人真正盯着的那个数，字重高一档。 */
@Composable
private fun RateLine(prefix: String, value: String, emphasized: Boolean) {
    val colors = HgTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = prefix, style = HgTheme.typography.caption, color = colors.mutedForeground)
        Text(
            text = value,
            style = if (emphasized) HgTheme.typography.bodyMedium else HgTheme.typography.small,
            color = if (emphasized) colors.foreground else colors.mutedForeground,
        )
    }
}
