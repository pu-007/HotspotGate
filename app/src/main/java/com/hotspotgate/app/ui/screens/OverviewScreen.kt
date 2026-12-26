package com.hotspotgate.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.bytesMeasure
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.core.formatLimit
import com.hotspotgate.app.core.formatDurationCompact
import com.hotspotgate.app.core.formatRate
import com.hotspotgate.app.core.greeting
import com.hotspotgate.app.core.rateMeasure
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.hotspot.ChartRange
import com.hotspotgate.app.hotspot.DhcpReservationClient
import com.hotspotgate.app.hotspot.DhcpServiceStatus
import com.hotspotgate.app.ui.ChartUiState
import com.hotspotgate.app.ui.components.AreaChart
import com.hotspotgate.app.ui.components.AvatarStack
import com.hotspotgate.app.ui.components.Banner
import com.hotspotgate.app.ui.components.CardHeader
import com.hotspotgate.app.ui.components.EmptyState
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgIconButtonStyle
import com.hotspotgate.app.ui.components.HgSegmented
import com.hotspotgate.app.ui.components.LiveWave
import com.hotspotgate.app.ui.components.ProgressBar
import com.hotspotgate.app.ui.components.RollingNumber
import com.hotspotgate.app.ui.components.SlidingRows
import com.hotspotgate.app.ui.components.PulseDot
import com.hotspotgate.app.ui.components.Spinner
import com.hotspotgate.app.ui.components.Tone
import com.hotspotgate.app.ui.components.entrance
import com.hotspotgate.app.ui.components.pressable
import com.hotspotgate.app.ui.components.rememberEntranceClock
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgSpace
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** 概览页上所有能点的东西。 */
class OverviewActions(
    val onEnable: () -> Unit,
    val onRequestDisable: () -> Unit,
    val onRequestRestart: () -> Unit,
    val onRetryRoot: () -> Unit,
    val onDismissError: () -> Unit,
    val onOpenShare: () -> Unit,
    val onCopyAddress: (String) -> Unit,
    val onOpenDevices: () -> Unit,
    val onOpenDevice: (ClientDevice) -> Unit,
    val onOpenSim: () -> Unit,
    val onOpenAccessSettings: () -> Unit,
    val onSelectRange: (ChartRange) -> Unit,
)

@Composable
fun OverviewScreen(
    state: GateState,
    /** 在线设备，已经按粘滞规则排好。 */
    clients: List<ClientDevice>,
    chart: ChartUiState,
    listState: LazyListState,
    contentPadding: PaddingValues,
    actions: OverviewActions,
) {
    val status = state.status
    val clock = rememberEntranceClock()
    val context = LocalContext.current.applicationContext
    var dhcpService by remember { mutableStateOf(DhcpServiceStatus()) }

    LaunchedEffect(context) {
        while (isActive) {
            dhcpService = DhcpReservationClient.serviceStatus(context)
            delay(5_000L)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(HgSpace.cardGap),
    ) {
        item(key = "header") {
            PageHeader(
                title = "HotspotGate",
                eyebrow = greeting(),
                modifier = Modifier.entrance(clock, 0),
                trailing = {
                    HgIconButton(
                        icon = LucideIcons.QrCode,
                        contentDescription = "扫码连接",
                        onClick = actions.onOpenShare,
                        size = 44.dp,
                    )
                },
            )
        }

        if (!status.rootAvailable) {
            item(key = "root") {
                Banner(
                    title = "没有 root 权限",
                    message = "开关热点、统计设备都要 root。打开 Magisk → 超级用户，把 HotspotGate 的开关打开。",
                    tone = Tone.Warning,
                    actionText = "重新检测",
                    onAction = actions.onRetryRoot,
                    modifier = Modifier.entrance(clock, 1),
                )
            }
        } else {
            status.error?.let { error ->
                item(key = "error") {
                    Banner(
                        title = "热点出了点问题",
                        message = error,
                        tone = Tone.Danger,
                        actionText = "知道了",
                        onAction = actions.onDismissError,
                    )
                }
            }
        }

        state.webServerError?.let { error ->
            item(key = "web-error") {
                Banner(title = "后台没能启动", message = error, tone = Tone.Warning)
            }
        }

        if (status.enabled && state.access.enabled && !state.access.active && state.access.error != null) {
            item(key = "domain") {
                Banner(
                    title = "${state.access.domain} 暂时打不开",
                    message = "${state.access.error}。后台仍可以用 IP 访问。",
                    tone = Tone.Info,
                    actionText = "查看设置",
                    onAction = actions.onOpenAccessSettings,
                )
            }
        }

        item(key = "hero") {
            HeroCard(state, clients, actions, Modifier.entrance(clock, 1))
        }

        item(key = "tiles") {
            // 两张卡一样高：右边那张多一根进度条，不拉齐的话底边会错开
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).entrance(clock, 2),
                horizontalArrangement = Arrangement.spacedBy(HgSpace.cardGap),
            ) {
                TodayTile(state, Modifier.weight(1f).fillMaxHeight())
                DataSimTile(state, actions.onOpenSim, Modifier.weight(1f).fillMaxHeight())
            }
        }

        item(key = "system-status") {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(HgSpace.cardGap),
            ) {
                val battery = status.batteryPercent
                StatTile(
                    icon = LucideIcons.Activity,
                    label = "手机电量",
                    value = "$battery",
                    numeric = battery.toDouble(),
                    unit = "%",
                    caption = when {
                        status.batteryCharging -> "正在充电"
                        status.batteryPlugged -> "已接电 · 未充电"
                        else -> "未接电"
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )

                val value = when {
                    !dhcpService.checked -> "检测中"
                    !dhcpService.available -> "不可用"
                    dhcpService.hookLoaded -> "已加载"
                    else -> "未加载"
                }
                StatTile(
                    icon = LucideIcons.Network,
                    label = "DHCP 服务",
                    value = value,
                    numeric = if (dhcpService.hookLoaded) 1.0 else 0.0,
                    unit = "",
                    caption = when {
                        !dhcpService.checked -> "正在检查 Vector Hook"
                        !dhcpService.available -> "地址保留模块没有响应"
                        dhcpService.hookLoaded -> "固定地址服务已运行"
                        else -> "Vector Hook 尚未运行"
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }

        item(key = "trend") {
            TrendCard(chart, actions.onSelectRange, Modifier.entrance(clock, 3))
        }

        item(key = "devices") {
            OnlineDevicesCard(state, clients, actions, Modifier.entrance(clock, 4))
        }
    }
}

// —— 英雄卡 ——

@Composable
private fun HeroCard(state: GateState, clients: List<ClientDevice>, actions: OverviewActions, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (c.isDark) 0.dp else 22.dp,
                shape = HgShapes.hero,
                ambientColor = c.brand,
                spotColor = c.brand,
            )
            .clip(HgShapes.hero)
            .background(c.brand)
            .drawBehind {
                // 右上角一团薄荷色的光，左下角一层更淡的白，深色块才不显得死板
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(c.glow.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(size.width * 0.95f, -size.height * 0.05f),
                        radius = size.width * 0.85f,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
                        center = Offset(0f, size.height),
                        radius = size.width * 0.7f,
                    )
                )
            },
    ) {
        AnimatedContent(
            targetState = state.status.enabled,
            transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(180)) },
            label = "hero-state",
        ) { enabled ->
            if (enabled) HeroRunning(state, clients, actions) else HeroStopped(state, actions)
        }
    }
}

@Composable
private fun HeroRunning(state: GateState, clients: List<ClientDevice>, actions: OverviewActions) {
    val c = HgTheme.colors
    val status = state.status
    val traffic = state.traffic
    var menuOpen by remember { mutableStateOf(false) }
    val uptime = rememberTicking(status.uptimeMs, periodMs = 15_000L) { status.uptimeMs }

    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status.busy) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { Spinner(c.onBrand, size = 13.dp) }
            } else {
                PulseDot(color = c.live, size = 8.dp)
            }
            Text(
                text = if (status.busy) "正在切换" else "运行中",
                style = HgTheme.type.captionStrong,
                color = c.onBrand,
                modifier = Modifier.padding(start = 4.dp),
            )
            Text(
                text = buildString {
                    append(" · ").append(state.config.band.label)
                    if (uptime > 60_000) append(" · 已运行 ").append(formatDurationCompact(uptime))
                },
                style = HgTheme.type.caption,
                color = c.onBrand2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                HgIconButton(
                    icon = LucideIcons.Ellipsis,
                    contentDescription = "更多操作",
                    onClick = { menuOpen = true },
                    style = HgIconButtonStyle.OnBrand,
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                HeroMenu(
                    expanded = menuOpen,
                    onDismiss = { menuOpen = false },
                    onRestart = {
                        menuOpen = false
                        actions.onRequestRestart()
                    },
                    onDisable = {
                        menuOpen = false
                        actions.onRequestDisable()
                    },
                )
            }
        }

        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                state.config.ssid,
                style = HgTheme.type.h3,
                color = c.onBrand,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (state.config.security.needsPassword) {
                Icon(LucideIcons.Lock, contentDescription = "已加密", tint = c.onBrand2, modifier = Modifier.size(13.dp))
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            val down = rateMeasure(traffic.rxRate)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                RollingNumber(
                    text = down.value,
                    value = traffic.rxRate.toDouble(),
                    style = HgTheme.type.display,
                    color = c.onBrand,
                )
                Column(Modifier.padding(start = 6.dp, bottom = 6.dp)) {
                    // 单位换档（KB/s ↔ MB/s）不常发生，淡入淡出就够了，别跟着数字一起滚
                    AnimatedContent(
                        targetState = down.unit,
                        transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(160)) },
                        label = "rate-unit",
                    ) { unit ->
                        Text(unit, style = HgTheme.type.calloutStrong, color = c.onBrand2)
                    }
                    Text("下行", style = HgTheme.type.micro, color = c.onBrand2.copy(alpha = 0.75f))
                }
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(LucideIcons.ArrowUp, contentDescription = null, tint = c.onBrand2, modifier = Modifier.size(13.dp))
                    RollingNumber(
                        text = formatRate(traffic.txRate),
                        value = traffic.txRate.toDouble(),
                        style = HgTheme.type.calloutStrong.copy(fontFeatureSettings = "tnum"),
                        color = c.onBrand,
                    )
                }
                Text("上行", style = HgTheme.type.micro, color = c.onBrand2.copy(alpha = 0.75f))
            }
        }

        LiveWave(
            samples = state.rateHistory,
            lineColor = c.glow,
            secondaryColor = Color.White.copy(alpha = 0.28f),
            modifier = Modifier.fillMaxWidth().height(72.dp).padding(top = 8.dp),
        )

        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 18.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val address = (state.domainWebUrl ?: state.status.webUrl(state.config.webPort))?.removePrefix("http://")
            if (address != null) {
                AddressChip(text = address, onClick = { actions.onCopyAddress(address) })
            }
            Box(Modifier.weight(1f, fill = true))
            Row(
                modifier = Modifier.pressable(onClick = actions.onOpenDevices),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (clients.isNotEmpty()) {
                    AvatarStack(
                        kinds = clients.map { it.kind },
                        ring = c.brand,
                        size = 26.dp,
                    )
                }
                Text(
                    text = if (clients.isEmpty()) "暂无设备" else "${clients.size} 台",
                    style = HgTheme.type.captionStrong,
                    color = c.onBrand,
                    modifier = Modifier.padding(start = if (clients.isEmpty()) 0.dp else 7.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroStopped(state: GateState, actions: OverviewActions) {
    val c = HgTheme.colors
    val status = state.status
    Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.busy) {
                Spinner(c.onBrand, size = 13.dp)
            } else {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(c.onBrand2.copy(alpha = 0.6f)))
            }
            Text(
                if (status.busy) "正在开启" else "已关闭",
                style = HgTheme.type.captionStrong,
                color = c.onBrand2,
            )
        }
        Text("热点没有开", style = HgTheme.type.h1, color = c.onBrand, modifier = Modifier.padding(top = 6.dp))
        Text(
            text = if (status.rootAvailable) "开启后，附近的设备扫一下二维码就能连上。" else "需要先给 HotspotGate 授予 root 权限。",
            style = HgTheme.type.callout,
            color = c.onBrand2,
        )
        HgButton(
            text = "开启热点",
            onClick = actions.onEnable,
            style = HgButtonStyle.OnBrand,
            size = HgButtonSize.Large,
            icon = LucideIcons.Power,
            loading = status.busy,
            enabled = status.rootAvailable,
            fill = true,
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun HeroMenu(expanded: Boolean, onDismiss: () -> Unit, onRestart: () -> Unit, onDisable: () -> Unit) {
    val c = HgTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = c.surface,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, c.border),
    ) {
        DropdownMenuItem(
            text = { Text("重启热点", style = HgTheme.type.body) },
            onClick = onRestart,
            leadingIcon = { Icon(LucideIcons.RotateCw, contentDescription = null, modifier = Modifier.size(18.dp)) },
            colors = MenuDefaults.itemColors(textColor = c.text, leadingIconColor = c.text2),
        )
        DropdownMenuItem(
            text = { Text("关闭热点", style = HgTheme.type.body) },
            onClick = onDisable,
            leadingIcon = { Icon(LucideIcons.Power, contentDescription = null, modifier = Modifier.size(18.dp)) },
            colors = MenuDefaults.itemColors(textColor = c.dangerText, leadingIconColor = c.danger),
        )
    }
}

/** 后台地址的胶囊。点一下就复制。 */
@Composable
private fun AddressChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    Row(
        modifier = modifier
            .pressable(onClick = onClick)
            .clip(HgShapes.pill)
            .background(Color.White.copy(alpha = 0.13f))
            .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(LucideIcons.Globe, contentDescription = null, tint = c.glow, modifier = Modifier.size(14.dp))
        Text(text, style = HgTheme.type.captionStrong, color = c.onBrand, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(LucideIcons.Copy, contentDescription = "复制地址", tint = c.onBrand2, modifier = Modifier.size(12.dp))
    }
}

/** 隔一段时间重新读一次某个会自己变的值（比如运行时长）。 */
@Composable
private fun rememberTicking(key: Any, periodMs: Long, read: () -> Long): Long {
    var value by remember { mutableLongStateOf(read()) }
    LaunchedEffect(key) {
        while (true) {
            value = read()
            delay(periodMs)
        }
    }
    return value
}

// —— 统计小卡 ——

@Composable
private fun StatTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    numeric: Double,
    unit: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    progress: Float? = null,
    progressColor: Color = HgTheme.colors.accent,
    onClick: (() -> Unit)? = null,
) {
    val c = HgTheme.colors
    HgCard(modifier = modifier, padding = PaddingValues(16.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = c.text3, modifier = Modifier.size(15.dp))
            Text(label, style = HgTheme.type.captionStrong, color = c.text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            RollingNumber(text = value, value = numeric, style = HgTheme.type.metric, color = c.text)
            Text(unit, style = HgTheme.type.calloutStrong, color = c.text3, modifier = Modifier.padding(start = 3.dp, bottom = 2.dp))
        }
        if (progress != null) {
            ProgressBar(progress = progress, color = progressColor, height = 5.dp, modifier = Modifier.padding(top = 10.dp))
        }
        if (caption != null) {
            Text(
                caption,
                style = HgTheme.type.caption,
                color = c.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = if (progress != null) 7.dp else 4.dp),
            )
        }
    }
}

@Composable
private fun TodayTile(state: GateState, modifier: Modifier = Modifier) {
    val total = state.traffic.todayRx + state.traffic.todayTx
    val measure = bytesMeasure(total)
    StatTile(
        icon = LucideIcons.Activity,
        label = "今日流量",
        value = measure.value,
        numeric = total.toDouble(),
        unit = measure.unit,
        caption = "↓ ${formatBytes(state.traffic.todayRx)}  ↑ ${formatBytes(state.traffic.todayTx)}",
        modifier = modifier,
    )
}

@Composable
private fun DataSimTile(state: GateState, onOpenSim: () -> Unit, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    val sim = state.dataSim
    if (sim == null) {
        val measure = bytesMeasure(state.traffic.totalRx + state.traffic.totalTx)
        StatTile(
            icon = LucideIcons.Wifi,
            label = "本次热点",
            value = measure.value,
            numeric = (state.traffic.totalRx + state.traffic.totalTx).toDouble(),
            unit = measure.unit,
            caption = "热点开启以来",
            modifier = modifier,
        )
        return
    }
    val measure = bytesMeasure(sim.consumedBytes)
    val color = when {
        sim.breached -> c.danger
        sim.usedRatio >= 0.8f -> c.warning
        else -> c.accent
    }
    StatTile(
        icon = LucideIcons.CardSim,
        label = "${sim.carrierName} · 本月",
        value = measure.value,
        numeric = sim.consumedBytes.toDouble(),
        unit = measure.unit,
        caption = if (sim.quotaEnabled) "上限 ${formatLimit(sim.limitBytes)} · 剩 ${formatBytes(sim.remainingBytes)}" else "没有设上限",
        progress = if (sim.quotaEnabled) sim.usedRatio else null,
        progressColor = color,
        onClick = onOpenSim,
        modifier = modifier,
    )
}

// —— 趋势 ——

private val TREND_RANGES = listOf(ChartRange.HOUR, ChartRange.DAY, ChartRange.WEEK)

@Composable
private fun TrendCard(chart: ChartUiState, onSelectRange: (ChartRange) -> Unit, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    val points = chart.series?.points.orEmpty()
    val total = points.sumOf { it.rxBytes + it.txBytes }
    HgCard(modifier = modifier) {
        CardHeader(
            title = "流量趋势",
            subtitle = if (chart.series == null) "正在读取…" else "最近 ${chart.range.label} · 共 ${formatBytes(total)}",
        )
        HgSegmented(
            options = TREND_RANGES,
            selected = chart.range,
            onSelect = onSelectRange,
            label = { it.label },
            height = 34.dp,
            modifier = Modifier.padding(top = 14.dp, bottom = 16.dp),
        )
        Box {
            AreaChart(
                points = points,
                xLabel = { chartAxisLabel(chart.range, it) },
                tooltipTitle = { chartTooltipTitle(chart.range, it.bucketStart) },
            )
            if (chart.series != null && total == 0L) {
                Text(
                    "这段时间还没有流量",
                    style = HgTheme.type.callout,
                    color = c.text3,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

// —— 在线设备 ——

@Composable
private fun OnlineDevicesCard(state: GateState, clients: List<ClientDevice>, actions: OverviewActions, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    HgCard(modifier = modifier, padding = PaddingValues(top = 16.dp, bottom = 6.dp)) {
        CardHeader(
            title = "在线设备",
            subtitle = if (clients.isEmpty()) null else "${clients.size} 台 · 按网速排序",
            modifier = Modifier.padding(horizontal = 18.dp),
            trailing = {
                if (clients.isNotEmpty()) {
                    Row(
                        Modifier.pressable(onClick = actions.onOpenDevices).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("全部", style = HgTheme.type.calloutStrong, color = c.accent)
                        Icon(LucideIcons.ChevronRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    }
                }
            },
        )
        if (clients.isEmpty()) {
            EmptyState(
                icon = if (state.status.enabled) LucideIcons.Wifi else LucideIcons.WifiOff,
                title = if (state.status.enabled) "还没有设备连接" else "热点关着",
                message = if (state.status.enabled) "让对方扫一下二维码就能加入" else "开启热点后，连进来的设备会出现在这里",
                action = if (state.status.enabled) {
                    {
                        HgButton(
                            text = "显示二维码",
                            onClick = actions.onOpenShare,
                            style = HgButtonStyle.Tonal,
                            size = HgButtonSize.Small,
                            icon = LucideIcons.QrCode,
                        )
                    }
                } else {
                    null
                },
            )
        } else {
            SlidingRows(clients.take(PREVIEW_COUNT), keyOf = { it.id }, modifier = Modifier.padding(top = 8.dp)) { index, client ->
                DeviceRow(client = client, onClick = { actions.onOpenDevice(client) }, divider = index > 0)
            }
        }
    }
}

private const val PREVIEW_COUNT = 4
