package com.hotspotgate.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.LanDomainRules
import com.hotspotgate.app.data.ThemeMode
import com.hotspotgate.app.ui.components.CenterNote
import com.hotspotgate.app.ui.components.ChoiceRow
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgIconButtonStyle
import com.hotspotgate.app.ui.components.HgSegmented
import com.hotspotgate.app.ui.components.HgSheet
import com.hotspotgate.app.ui.components.HgSwitch
import com.hotspotgate.app.ui.components.HgTextField
import com.hotspotgate.app.ui.components.ListGroup
import com.hotspotgate.app.ui.components.ListRow
import com.hotspotgate.app.ui.components.SheetActions
import com.hotspotgate.app.ui.components.SheetHeader
import com.hotspotgate.app.ui.components.TileColors
import com.hotspotgate.app.ui.components.entrance
import com.hotspotgate.app.ui.components.pressable
import com.hotspotgate.app.ui.components.rememberEntranceClock
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

enum class SettingsPage { Main, Hotspot, WebAuth }

class SettingsActions(
    val onSaveHotspot: (HotspotConfig, restart: Boolean, onDone: () -> Unit) -> Unit,
    val onUpdate: (success: String?, transform: (HotspotConfig) -> HotspotConfig) -> Unit,
    val onSetDomain: (enabled: Boolean?, domain: String?, onDone: () -> Unit) -> Unit,
    val onSaveWebAuth: (enabled: Boolean, username: String, password: String?, onDone: () -> Unit) -> Unit,
    val onCopy: (label: String, value: String) -> Unit,
    val onRetryRoot: () -> Unit,
)

private enum class SettingsSheet { Domain, Port, Interval }

@Composable
fun SettingsScreen(
    state: GateState,
    page: SettingsPage,
    onNavigate: (SettingsPage) -> Unit,
    versionName: String,
    saving: Set<String>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    actions: SettingsActions,
) {
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (slideInHorizontally(tween(320)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(240))) togetherWith
                (slideOutHorizontally(tween(260)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(160)))
        },
        label = "settings-page",
        modifier = Modifier.fillMaxSize(),
    ) { target ->
        when (target) {
            SettingsPage.Main -> SettingsMain(state, onNavigate, versionName, listState, contentPadding, actions)
            SettingsPage.Hotspot -> HotspotSettingsPage(
                config = state.config,
                hotspotRunning = state.status.enabled,
                saving = "hotspot-config" in saving,
                contentPadding = contentPadding,
                onBack = { onNavigate(SettingsPage.Main) },
                onSave = actions.onSaveHotspot,
            )
            SettingsPage.WebAuth -> WebAuthPage(
                config = state.config,
                saving = "web-auth" in saving,
                contentPadding = contentPadding,
                onBack = { onNavigate(SettingsPage.Main) },
                onSave = actions.onSaveWebAuth,
            )
        }
    }
}

@Composable
private fun SettingsMain(
    state: GateState,
    onNavigate: (SettingsPage) -> Unit,
    versionName: String,
    listState: LazyListState,
    contentPadding: PaddingValues,
    actions: SettingsActions,
) {
    val config = state.config
    val status = state.status
    val access = state.access
    val clock = rememberEntranceClock()
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(key = "header") {
            PageHeader(title = "设置", modifier = Modifier.entrance(clock, 0).padding(bottom = 0.dp))
        }

        item(key = "hotspot") {
            ListGroup(title = "热点", modifier = Modifier.entrance(clock, 1)) {
                val open = { onNavigate(SettingsPage.Hotspot) }
                ListRow("网络名称", value = config.ssid, icon = LucideIcons.Wifi, iconColor = TileColors.Teal, divider = false, onClick = open)
                ListRow(
                    "密码",
                    value = if (config.security.needsPassword) "•".repeat(10) else "不需要",
                    icon = LucideIcons.KeyRound,
                    iconColor = TileColors.Indigo,
                    onClick = open,
                )
                ListRow("加密方式", value = config.security.label, icon = LucideIcons.ShieldCheck, iconColor = TileColors.Violet, onClick = open)
                ListRow("频段", value = config.band.label, icon = LucideIcons.Radio, iconColor = TileColors.Sky, onClick = open)
            }
        }

        item(key = "access") {
            val primary = state.preferredWebUrl?.removePrefix("http://")
            val ipUrl = status.webUrl(config.webPort)?.removePrefix("http://")
            ListGroup(
                title = "后台访问",
                footer = "连上热点的设备，在浏览器里打开上面的地址就能管理热点。",
                modifier = Modifier.entrance(clock, 2),
            ) {
                ListRow(
                    title = "后台地址",
                    subtitle = when {
                        primary == null -> "热点开着时才有"
                        primary != ipUrl && ipUrl != null -> "$primary\n也可以用 $ipUrl"
                        else -> primary
                    },
                    icon = LucideIcons.Globe,
                    iconColor = TileColors.Cyan,
                    divider = false,
                    trailing = if (primary != null) {
                        {
                            HgIconButton(
                                LucideIcons.Copy,
                                "复制后台地址",
                                onClick = { actions.onCopy("后台地址", "http://$primary") },
                                style = HgIconButtonStyle.Sunken,
                                size = 36.dp,
                                iconSize = 16.dp,
                            )
                        }
                    } else {
                        null
                    },
                )
                ListRow(
                    title = "固定域名",
                    subtitle = when {
                        !access.enabled -> "关着，只能用 IP 打开"
                        !status.enabled -> "${access.domain} · 热点开了才生效"
                        access.active -> "${access.domain} · 已生效"
                        access.error != null -> "${access.domain} · ${access.error}"
                        else -> "${access.domain} · 正在生效"
                    },
                    icon = LucideIcons.Link,
                    iconColor = TileColors.Teal,
                    onClick = { sheet = SettingsSheet.Domain },
                    trailing = {
                        HgSwitch(
                            checked = access.enabled,
                            onCheckedChange = { actions.onSetDomain(it, null) {} },
                        )
                    },
                )
                ListRow(
                    title = "登录保护",
                    value = if (config.webAuthEnabled) "开着" else "关着",
                    subtitle = if (config.webAuthEnabled) null else "谁连上热点都能打开后台",
                    icon = LucideIcons.Lock,
                    iconColor = TileColors.Violet,
                    onClick = { onNavigate(SettingsPage.WebAuth) },
                )
                ListRow(
                    title = "端口",
                    value = config.webPort.toString(),
                    icon = LucideIcons.Hash,
                    iconColor = TileColors.Slate,
                    onClick = { sheet = SettingsSheet.Port },
                )
            }
        }

        item(key = "run") {
            ListGroup(title = "运行", modifier = Modifier.entrance(clock, 3)) {
                ToggleRow(
                    title = "开机自启",
                    subtitle = "手机重启后自动拉起服务；MIUI 还需单独允许",
                    checked = config.autoStartOnBoot,
                    icon = LucideIcons.Power,
                    color = TileColors.Green,
                    divider = false,
                ) { value ->
                    actions.onUpdate(null) { it.copy(autoStartOnBoot = value) }
                    if (android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
                        openMiuiAutoStartSettings(context)
                    }
                }
                if (android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
                    ListRow(
                        title = "MIUI 自启动权限",
                        value = "去设置",
                        subtitle = "确认允许 HotspotGate 自启动",
                        icon = LucideIcons.Power,
                        iconColor = TileColors.Green,
                        onClick = { openMiuiAutoStartSettings(context) },
                    )
                }
                ToggleRow(
                    title = "自动开启热点",
                    subtitle = "服务起来后立刻开热点",
                    checked = config.autoEnableHotspot,
                    icon = LucideIcons.Zap,
                    color = TileColors.Amber,
                ) { value -> actions.onUpdate(null) { it.copy(autoEnableHotspot = value) } }
                ToggleRow(
                    title = "掉线自动恢复",
                    subtitle = "被系统关掉时自动重开；你自己关的不会",
                    checked = config.keepHotspotAlive,
                    icon = LucideIcons.HeartPulse,
                    color = TileColors.Rose,
                ) { value -> actions.onUpdate(null) { it.copy(keepHotspotAlive = value) } }
            }
        }

        item(key = "stats") {
            ListGroup(title = "统计", modifier = Modifier.entrance(clock, 4)) {
                ListRow(
                    title = "刷新间隔",
                    value = "${config.refreshIntervalMs / 1000} 秒",
                    icon = LucideIcons.Timer,
                    iconColor = TileColors.Slate,
                    divider = false,
                    onClick = { sheet = SettingsSheet.Interval },
                )
                ToggleRow(
                    title = "精确分设备流量",
                    subtitle = "关掉系统转发加速，换来每台设备的网速；略费电",
                    checked = config.preciseClientTraffic,
                    icon = LucideIcons.ChartColumn,
                    color = TileColors.Teal,
                ) { value ->
                    actions.onUpdate(if (value) "已打开，下次开热点时完全生效" else null) {
                        it.copy(preciseClientTraffic = value)
                    }
                }
            }
        }

        item(key = "appearance") {
            ListGroup(title = "外观", modifier = Modifier.entrance(clock, 5)) {
                Box(Modifier.padding(14.dp)) {
                    HgSegmented(
                        options = ThemeMode.entries,
                        selected = config.themeMode,
                        onSelect = { mode -> actions.onUpdate(null) { it.copy(themeMode = mode) } },
                        label = { it.label },
                    )
                }
            }
        }

        item(key = "about") {
            ListGroup(title = "关于") {
                ListRow("版本", value = versionName, icon = LucideIcons.Info, iconColor = TileColors.Gray, divider = false)
                ListRow(
                    title = "Root 权限",
                    value = if (status.rootAvailable) "已授权" else "没拿到",
                    icon = LucideIcons.Fingerprint,
                    iconColor = if (status.rootAvailable) TileColors.Green else TileColors.Amber,
                    onClick = if (status.rootAvailable) null else actions.onRetryRoot,
                )
                ListRow("热点网卡", value = status.interfaceName ?: "—", icon = LucideIcons.Network, iconColor = TileColors.Slate)
                ListRow(
                    title = "网关 IP",
                    value = status.gatewayIpv4 ?: "—",
                    icon = LucideIcons.Monitor,
                    iconColor = TileColors.Slate,
                    onClick = status.gatewayIpv4?.let { ip -> { actions.onCopy("网关 IP", ip) } },
                    trailing = if (status.gatewayIpv4 != null) {
                        { androidx.compose.material3.Icon(LucideIcons.Copy, contentDescription = null, tint = HgTheme.colors.text4, modifier = Modifier.padding(start = 2.dp).height(15.dp)) }
                    } else {
                        null
                    },
                )
            }
        }

        item(key = "footer") {
            CenterNote("HotspotGate · 热点门", Modifier.padding(top = 4.dp))
        }
    }

    when (sheet) {
        SettingsSheet.Domain -> DomainSheet(
            current = access.domain,
            enabled = access.enabled,
            saving = false,
            onSave = { domain -> actions.onSetDomain(true, domain) { sheet = null } },
            onDismiss = { sheet = null },
        )
        SettingsSheet.Port -> PortSheet(
            current = config.webPort,
            onSave = { port -> actions.onUpdate("后台改到端口 $port 了") { it.copy(webPort = port) } },
            onDismiss = { sheet = null },
        )
        SettingsSheet.Interval -> IntervalSheet(
            current = config.refreshIntervalMs,
            onSelect = { ms -> actions.onUpdate(null) { it.copy(refreshIntervalMs = ms) } },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

private fun openMiuiAutoStartSettings(context: android.content.Context) {
    val intent = Intent("miui.intent.action.OP_AUTO_START").apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        setPackage("com.miui.securitycenter")
        putExtra("extra_pkgname", context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }
}

/** 开关行：整行可点，点哪儿都是切换。 */
@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: androidx.compose.ui.graphics.Color,
    divider: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconColor = color,
        divider = divider,
        onClick = { onChange(!checked) },
        trailing = { HgSwitch(checked = checked, onCheckedChange = onChange) },
    )
}

// —— 弹窗 ——

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomainSheet(
    current: String,
    enabled: Boolean,
    saving: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(current) }
    val normalized = LanDomainRules.normalize(value)
    val error = if (value.isBlank()) null else LanDomainRules.validate(normalized)

    HgSheet(onDismiss = onDismiss) { dismiss ->
        val c = HgTheme.colors
        SheetHeader(title = "固定域名", subtitle = "连上热点后，在浏览器里输入它就能打开后台", onClose = dismiss)
        Column(Modifier.padding(horizontal = 18.dp)) {
            HgTextField(
                value = value,
                onValueChange = { value = it.trim().lowercase().take(63) },
                label = "域名",
                placeholder = "gate.lan",
                error = error,
                helper = "至少两段，只用小写字母、数字和连字符。别用 .local，那是 mDNS 的。",
                leadingIcon = LucideIcons.Link,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                listOf("gate.lan", "hotspot.lan", "wifi.lan", "router.lan").forEach { preset ->
                    val active = normalized == preset
                    Box(
                        Modifier
                            .height(32.dp)
                            .pressable { value = preset }
                            .clip(HgShapes.pill)
                            .background(if (active) c.accentSoft else c.sunken)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(preset, style = HgTheme.type.captionStrong, color = if (active) c.accentText else c.text2)
                    }
                }
            }
            Text(
                "浏览器有时会把 gate.lan 当成搜索词，输入时带上 http:// 或末尾加个 / 就好。",
                style = HgTheme.type.caption,
                color = c.text3,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
        SheetActions {
            HgButton(
                text = if (enabled && normalized == current) "已在使用" else "使用这个域名",
                onClick = { onSave(normalized) },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                loading = saving,
                enabled = error == null && normalized.isNotEmpty() && !(enabled && normalized == current),
                fill = true,
            )
        }
    }
}

@Composable
private fun PortSheet(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(current.toString()) }
    val port = value.toIntOrNull()
    val error = when {
        value.isBlank() -> null
        port == null || port !in 1024..65535 -> "要在 1024–65535 之间"
        else -> null
    }
    HgSheet(onDismiss = onDismiss) { dismiss ->
        SheetHeader(title = "后台端口", subtitle = "端口被别的程序占了才需要改", onClose = dismiss)
        Column(Modifier.padding(horizontal = 18.dp)) {
            HgTextField(
                value = value,
                onValueChange = { input -> value = input.filter { it.isDigit() }.take(5) },
                label = "端口",
                placeholder = "8080",
                error = error,
                helper = "改完后台会在新端口重新启动，地址里的端口也要跟着换。",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                mono = true,
            )
        }
        SheetActions {
            HgButton(
                text = "保存",
                onClick = {
                    port?.let(onSave)
                    dismiss()
                },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                enabled = error == null && port != null && port != current,
                fill = true,
            )
        }
    }
}

@Composable
private fun IntervalSheet(current: Long, onSelect: (Long) -> Unit, onDismiss: () -> Unit) {
    HgSheet(onDismiss = onDismiss) { dismiss ->
        SheetHeader(title = "刷新间隔", subtitle = "多久采一次网速和设备", onClose = dismiss)
        listOf(
            1_000L to "最跟手，root 命令跑得最勤",
            2_000L to "推荐，网速曲线够细",
            3_000L to "省一点电",
            5_000L to "更省电，曲线稍粗",
            10_000L to "最省电",
        ).forEach { (ms, description) ->
            ChoiceRow(
                title = "${ms / 1000} 秒",
                description = description,
                selected = current == ms,
                onClick = {
                    onSelect(ms)
                    dismiss()
                },
            )
        }
    }
}
