package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.hotspotgate.app.core.bytesMeasure
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.core.formatDateTime
import com.hotspotgate.app.core.formatDurationCompact
import com.hotspotgate.app.core.formatRelative
import com.hotspotgate.app.core.rateMeasure
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.db.DeviceKind
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.hotspot.ChartRange
import com.hotspotgate.app.hotspot.ChartSeries
import com.hotspotgate.app.hotspot.DhcpReservationLookup
import com.hotspotgate.app.hotspot.HotspotActionResult
import com.hotspotgate.app.ui.components.AreaChart
import com.hotspotgate.app.ui.components.Badge
import com.hotspotgate.app.ui.components.DeviceAvatar
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgConfirmDialog
import com.hotspotgate.app.ui.components.HgDivider
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgIconButtonStyle
import com.hotspotgate.app.ui.components.HgSheet
import com.hotspotgate.app.ui.components.HgTextField
import com.hotspotgate.app.ui.components.InfoLine
import com.hotspotgate.app.ui.components.RollingNumber
import com.hotspotgate.app.ui.components.SectionLabel
import com.hotspotgate.app.ui.components.Tone
import com.hotspotgate.app.ui.components.pressable
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 设备详情。看和改都在这一屏：上半部分是读数，下半部分是备注，改完点保存。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceSheet(
    mac: String,
    state: GateState,
    loadProfile: suspend (String) -> DeviceProfile?,
    loadGroups: suspend () -> List<String>,
    loadChart: suspend (String) -> ChartSeries?,
    loadReservation: suspend (String) -> DhcpReservationLookup,
    setReservation: suspend (String, String?) -> HotspotActionResult,
    onSave: (nickname: String?, tags: List<String>, group: String?) -> Unit,
    onForget: () -> Unit,
    onCopy: (label: String, value: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var profile by remember { mutableStateOf<DeviceProfile?>(null) }
    var groups by remember { mutableStateOf(emptyList<String>()) }
    var chart by remember { mutableStateOf<ChartSeries?>(null) }
    var reservation by remember(mac) { mutableStateOf<DhcpReservationLookup?>(null) }
    var reservationIp by remember(mac) { mutableStateOf("") }
    var reservationError by remember(mac) { mutableStateOf<String?>(null) }
    var reservationSaving by remember(mac) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(mac) {
        profile = loadProfile(mac)
        groups = loadGroups()
        chart = loadChart(mac)
        reservation = loadReservation(mac)
        reservationIp = reservation?.ip ?: state.clients.firstOrNull { it.mac == mac }?.ip.orEmpty()
    }

    val client = state.clients.firstOrNull { it.mac == mac }
    val online = client != null
    val kind = client?.kind ?: profile?.kind ?: DeviceKind.UNKNOWN
    val displayName = client?.name ?: profile?.displayName ?: "未知设备"

    var nickname by remember(profile) { mutableStateOf(profile?.nickname.orEmpty()) }
    var tags by remember(profile) { mutableStateOf(profile?.tagList.orEmpty()) }
    var group by remember(profile) { mutableStateOf(profile?.groupName.orEmpty()) }
    var tagInput by remember { mutableStateOf("") }
    var confirmForget by remember { mutableStateOf(false) }

    val changed = profile != null && (
        nickname.trim() != profile?.nickname.orEmpty() ||
            tags != profile?.tagList.orEmpty() ||
            group.trim() != profile?.groupName.orEmpty()
        )

    HgSheet(onDismiss = onDismiss) { dismiss ->
        val c = HgTheme.colors
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // —— 头部 ——
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 4.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DeviceAvatar(kind, size = 56.dp, online = online || profile == null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(displayName, style = HgTheme.type.h2, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (online) {
                            Badge("在线", tone = Tone.Success)
                        } else {
                            Badge(profile?.let { lastSeenLabel(it.lastSeenAt) } ?: "离线", tone = Tone.Neutral)
                        }
                        Text(
                            listOfNotNull(kind.displayName, client?.modelIdentifier ?: profile?.modelIdentifier).joinToString(" · "),
                            style = HgTheme.type.caption,
                            color = c.text3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HgIconButton(LucideIcons.Close, "关闭", onClick = dismiss, style = HgIconButtonStyle.Sunken, size = 34.dp, iconSize = 16.dp)
            }

            // —— 读数 ——
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (client != null && client.trafficAvailable) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val down = rateMeasure(client.rxRate)
                        val up = rateMeasure(client.txRate)
                        MetricBox("下行", down.value, down.unit, Modifier.weight(1f), numeric = client.rxRate.toDouble(), highlight = true)
                        MetricBox("上行", up.value, up.unit, Modifier.weight(1f), numeric = client.txRate.toDouble())
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (client != null) {
                        val session = bytesMeasure(client.rxBytes + client.txBytes)
                        MetricBox(
                            label = "这次连接",
                            value = if (client.trafficAvailable) session.value else "—",
                            unit = if (client.trafficAvailable) session.unit else "",
                            modifier = Modifier.weight(1f),
                            numeric = (client.rxBytes + client.txBytes).toDouble(),
                            caption = "已连 ${formatDurationCompact(client.connectedMillis)}",
                        )
                    }
                    val lifetime = (client?.let { it.lifetimeRxBytes + it.lifetimeTxBytes }
                        ?: profile?.let { it.totalRxBytes + it.totalTxBytes } ?: 0L)
                    val measure = bytesMeasure(lifetime)
                    MetricBox(
                        label = "累计",
                        value = measure.value,
                        unit = measure.unit,
                        modifier = Modifier.weight(1f),
                        numeric = lifetime.toDouble(),
                        caption = profile?.firstSeenAt?.takeIf { it > 0 }?.let { "自 ${formatDateTime(it).substringBefore(' ')}" },
                    )
                }

                chart?.let { series ->
                    val total = series.points.sumOf { it.rxBytes + it.txBytes }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(HgShapes.inner)
                            .background(c.sunken)
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("最近 24 小时", style = HgTheme.type.captionStrong, color = c.text3, modifier = Modifier.weight(1f))
                            Text(formatBytes(total), style = HgTheme.type.captionStrong.copy(fontFeatureSettings = "tnum"), color = c.text2)
                        }
                        Box(Modifier.padding(top = 10.dp)) {
                            AreaChart(
                                points = series.points,
                                chartHeight = 84.dp,
                                compact = true,
                                showTx = false,
                                xLabel = { chartAxisLabel(ChartRange.DAY, it) },
                                tooltipTitle = { chartTooltipTitle(ChartRange.DAY, it.bucketStart) },
                            )
                            if (total == 0L) {
                                Text(
                                    "这段时间没用流量",
                                    style = HgTheme.type.caption,
                                    color = c.text4,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                        }
                    }
                }
            }

            // —— 信息 ——
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp)) {
                SectionLabel("信息")
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(HgShapes.inner)
                        .background(c.sunken)
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                ) {
                    val ip = client?.ip ?: profile?.lastIp
                    if (ip != null) {
                        InfoLine(if (online) "IP" else "上次的 IP", ip, mono = true, trailing = { CopyMark { onCopy("IP", ip) } })
                        HgDivider()
                    }
                    InfoLine("MAC", mac, mono = true, trailing = { CopyMark { onCopy("MAC", mac) } })
                    val evidence = client?.kindEvidence ?: profile?.kindEvidence
                    if (evidence != null) {
                        HgDivider()
                        InfoLine("怎么认出来的", evidence)
                    }
                    profile?.firstSeenAt?.takeIf { it > 0 }?.let {
                        HgDivider()
                        InfoLine("第一次连上", formatDateTime(it))
                    }
                    if (!online) {
                        profile?.lastSeenAt?.takeIf { it > 0 }?.let {
                            HgDivider()
                            InfoLine("最后在线", "${formatDateTime(it)}（${formatRelative(it)}）")
                        }
                    }
                }
            }

            DhcpReservationEditor(
                state = reservation,
                ip = reservationIp,
                onlineIp = client?.ip ?: profile?.lastIp,
                error = reservationError,
                saving = reservationSaving,
                onIpChange = { reservationIp = it.take(15) },
                onSave = { requestedIp ->
                    coroutineScope.launch {
                        reservationSaving = true
                        when (val result = setReservation(mac, requestedIp)) {
                            is HotspotActionResult.Success -> {
                                reservation = loadReservation(mac)
                                reservationIp = reservation?.ip.orEmpty()
                                reservationError = null
                            }
                            is HotspotActionResult.Failure -> reservationError = result.reason
                        }
                        reservationSaving = false
                    }
                },
                onRemove = {
                    coroutineScope.launch {
                        reservationSaving = true
                        when (val result = setReservation(mac, null)) {
                            is HotspotActionResult.Success -> {
                                reservation = loadReservation(mac)
                                reservationIp = client?.ip ?: profile?.lastIp.orEmpty()
                                reservationError = null
                            }
                            is HotspotActionResult.Failure -> reservationError = result.reason
                        }
                        reservationSaving = false
                    }
                },
            )
            // —— 备注 ——
            Column(
                Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SectionLabel("备注", Modifier.padding(bottom = 0.dp))
                HgTextField(
                    value = nickname,
                    onValueChange = { nickname = it.take(40) },
                    label = "名字",
                    placeholder = profile?.let { it.detectedName ?: displayName } ?: displayName,
                    helper = "留空就用自动识别的名字",
                )

                Column {
                    Text("标签", style = HgTheme.type.captionStrong, color = c.text2, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
                    if (tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 10.dp),
                        ) {
                            tags.forEach { tag -> TagChip(tag) { tags = tags - tag } }
                        }
                    }
                    val addTag = {
                        val value = tagInput.trim()
                        if (value.isNotEmpty() && value !in tags && tags.size < 8) tags = tags + value
                        tagInput = ""
                    }
                    HgTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it.replace(",", "").take(16) },
                        placeholder = if (tags.size >= 8) "最多 8 个标签" else "加一个标签，比如 主力机",
                        leadingIcon = LucideIcons.Tag,
                        enabled = tags.size < 8,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addTag() }),
                        trailing = if (tagInput.isNotBlank()) {
                            { HgIconButton(LucideIcons.Plus, "添加标签", onClick = addTag, style = HgIconButtonStyle.Ghost, size = 40.dp, iconSize = 18.dp) }
                        } else {
                            null
                        },
                    )
                }

                Column {
                    HgTextField(
                        value = group,
                        onValueChange = { group = it.take(16) },
                        label = "分组",
                        placeholder = "比如 家里、办公室",
                        leadingIcon = LucideIcons.Folder,
                    )
                    val suggestions = groups.filter { it != group.trim() }.take(6)
                    if (suggestions.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp),
                        ) {
                            suggestions.forEach { name ->
                                SuggestionChip(name) { group = name }
                            }
                        }
                    }
                }
            }

            Column(
                Modifier.padding(start = 18.dp, end = 18.dp, top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HgButton(
                    text = "保存",
                    onClick = {
                        onSave(nickname.trim().ifEmpty { null }, tags, group.trim().ifEmpty { null })
                        dismiss()
                    },
                    style = HgButtonStyle.Primary,
                    enabled = changed,
                    fill = true,
                )
                if (!online && profile != null) {
                    HgButton(
                        text = "忘记这台设备",
                        onClick = { confirmForget = true },
                        style = HgButtonStyle.DangerSoft,
                        icon = LucideIcons.Trash,
                        fill = true,
                    )
                }
            }
        }

        if (confirmForget) {
            HgConfirmDialog(
                title = "忘记 $displayName？",
                message = "它的名字、标签和流量记录都会删掉。下次它再连上热点，会被当成一台新设备。",
                confirmText = "忘记",
                destructive = true,
                icon = LucideIcons.Trash,
                onConfirm = {
                    confirmForget = false
                    onForget()
                    dismiss()
                },
                onDismiss = { confirmForget = false },
            )
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    numeric: Double = 0.0,
    caption: String? = null,
    highlight: Boolean = false,
) {
    val c = HgTheme.colors
    Column(
        modifier
            .clip(HgShapes.inner)
            .background(if (highlight) c.accentSoft else c.sunken)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = HgTheme.type.captionStrong, color = if (highlight) c.accentText else c.text3)
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(text = value, value = numeric, style = HgTheme.type.metric, color = if (highlight) c.accentText else c.text)
            if (unit.isNotEmpty()) {
                Text(
                    unit,
                    style = HgTheme.type.captionStrong,
                    color = if (highlight) c.accentText.copy(alpha = 0.75f) else c.text3,
                    modifier = Modifier.padding(start = 3.dp, bottom = 3.dp),
                )
            }
        }
        if (caption != null) Text(caption, style = HgTheme.type.caption, color = c.text3)
    }
}

@Composable
private fun CopyMark(onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .pressable(pressedScale = 0.9f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(LucideIcons.Copy, contentDescription = "复制", tint = HgTheme.colors.text3, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun DhcpReservationEditor(
    state: DhcpReservationLookup?,
    ip: String,
    onlineIp: String?,
    error: String?,
    saving: Boolean,
    onIpChange: (String) -> Unit,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = HgTheme.colors
    Column(
        Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionLabel("DHCP 地址保留")
        when {
            state == null -> Text("正在读取地址保留状态…", style = HgTheme.type.caption, color = colors.text3)
            !state.available -> Text(
                "安装并启用 HotspotGate DHCP 保留 Vector 模块后可固定此设备的地址。",
                style = HgTheme.type.caption,
                color = colors.text3,
            )
            else -> {
                Text(
                    buildString {
                        if (state.ip == null) append("尚未保留地址。")
                        else append((if (state.manual) "手动保留 " else "自动保留 ") + state.ip + "。")
                        when {
                            !state.hookLoaded -> append("模块尚未连接热点，设置可先保存。")
                            state.activeIp == null -> append("暂未检测到有效租约。")
                            else -> append("当前租约 " + state.activeIp + "。")
                        }
                    },
                    style = HgTheme.type.caption,
                    color = colors.text3,
                )
                HgTextField(
                    value = ip,
                    onValueChange = onIpChange,
                    label = "固定 IPv4 地址",
                    placeholder = onlineIp ?: "192.168.104.128",
                    helper = "热点网段为 192.168.104.0/24，网关 192.168.104.95 不可用",
                )
                if (error != null) Text(error, style = HgTheme.type.caption, color = colors.text2)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HgButton(
                        text = if (saving) "保存中…" else "保存固定 IP",
                        enabled = !saving && (ip.isNotBlank() || onlineIp != null),
                        onClick = { onSave(ip.trim().ifEmpty { onlineIp.orEmpty() }) },
                    )
                    if (state.ip != null) HgButton(
                        text = "取消固定",
                        enabled = !saving,
                        style = HgButtonStyle.Secondary,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String, onRemove: () -> Unit) {
    val c = HgTheme.colors
    Row(
        Modifier
            .height(32.dp)
            .clip(HgShapes.pill)
            .background(c.accentSoft)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text, style = HgTheme.type.captionStrong, color = c.accentText)
        Box(
            Modifier.size(26.dp).pressable(pressedScale = 0.85f, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(LucideIcons.Close, contentDescription = "删除标签 $text", tint = c.accentText, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    val c = HgTheme.colors
    Box(
        Modifier
            .height(30.dp)
            .pressable(onClick = onClick)
            .clip(HgShapes.pill)
            .background(c.sunken)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = HgTheme.type.caption, color = c.text2)
    }
}
