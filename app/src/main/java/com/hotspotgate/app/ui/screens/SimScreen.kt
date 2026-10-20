package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.bytesMeasure
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.core.formatLimit
import com.hotspotgate.app.core.formatDate
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.sim.NetworkGeneration
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimCard
import com.hotspotgate.app.ui.SimAction
import com.hotspotgate.app.ui.SimBusy
import com.hotspotgate.app.ui.components.Badge
import com.hotspotgate.app.ui.components.Banner
import com.hotspotgate.app.ui.components.CenterNote
import com.hotspotgate.app.ui.components.EmptyState
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgConfirmDialog
import com.hotspotgate.app.ui.components.HgDivider
import com.hotspotgate.app.ui.components.HgSegmented
import com.hotspotgate.app.ui.components.HgSwitch
import com.hotspotgate.app.ui.components.RingProgress
import com.hotspotgate.app.ui.components.RollingNumber
import com.hotspotgate.app.ui.components.SignalBars
import com.hotspotgate.app.ui.components.Spinner
import com.hotspotgate.app.ui.components.Tone
import com.hotspotgate.app.ui.components.entrance
import com.hotspotgate.app.ui.components.pressable
import com.hotspotgate.app.ui.components.rememberEntranceClock
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgSpace
import com.hotspotgate.app.ui.theme.HgTheme

class SimActions(
    val onSetData: (SimCard, Boolean) -> Unit,
    val onSetPreference: (SimCard, NetworkPreference) -> Unit,
    val onRepair: (SimCard) -> Unit,
    val onSetDefault: (SimCard) -> Unit,
    val onRestore: (SimCard) -> Unit,
    val onEditQuota: (SimCard) -> Unit,
    val onEditUsage: (SimCard) -> Unit,
)

/** 一个等用户点头的 SIM 操作。 */
private sealed interface PendingSim {
    val sim: SimCard
    data class Data(override val sim: SimCard, val enabled: Boolean) : PendingSim
    data class Preference(override val sim: SimCard, val preference: NetworkPreference) : PendingSim
    data class Default(override val sim: SimCard) : PendingSim
}

@Composable
fun SimScreen(
    state: GateState,
    busy: Set<SimBusy>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    actions: SimActions,
) {
    val clock = rememberEntranceClock()
    var pending by remember { mutableStateOf<PendingSim?>(null) }
    val dataSim = state.dataSim

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(HgSpace.cardGap),
    ) {
        item(key = "header") {
            PageHeader(
                title = "SIM",
                subtitle = when {
                    state.sims.isEmpty() -> "没有读到卡"
                    dataSim != null -> "${state.sims.size} 张卡 · ${dataSim.carrierName}给热点供网"
                    else -> "${state.sims.size} 张卡"
                },
                modifier = Modifier.entrance(clock, 0),
            )
        }

        if (state.sims.isEmpty()) {
            item(key = "empty") {
                HgCard(modifier = Modifier.entrance(clock, 1)) {
                    EmptyState(
                        icon = LucideIcons.CardSim,
                        title = "没有读到 SIM 卡",
                        message = if (state.status.rootAvailable) "确认卡已经插好；刚插的卡要等几秒才能读到" else "读卡需要 root 权限",
                    )
                }
            }
        } else {
            items(state.sims, key = { it.subId }) { sim ->
                SimCardView(
                    sim = sim,
                    soleCard = state.sims.size == 1,
                    busy = busy,
                    actions = actions,
                    onRequest = { pending = it },
                    modifier = Modifier.entrance(clock, 1 + state.sims.indexOf(sim)),
                )
            }
            item(key = "note") {
                CenterNote(
                    "用量是整张卡的移动数据，手机自己用的也算在内——运营商就是这么计费的。",
                    Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    pending?.let { request ->
        val sim = request.sim
        val feedsHotspot = sim.isDefaultData
        when (request) {
            is PendingSim.Data -> HgConfirmDialog(
                title = if (request.enabled) "打开${sim.carrierName}的移动数据？" else "关掉${sim.carrierName}的移动数据？",
                message = when {
                    request.enabled -> "这张卡会重新开始用流量。"
                    feedsHotspot -> "它正在给热点供网，关掉以后，连着热点的设备都会没网。"
                    else -> "这张卡现在没在供网，关掉不影响热点。"
                },
                confirmText = if (request.enabled) "打开" else "关掉",
                destructive = !request.enabled && feedsHotspot,
                icon = LucideIcons.Power,
                onConfirm = {
                    pending = null
                    actions.onSetData(sim, request.enabled)
                },
                onDismiss = { pending = null },
            )

            is PendingSim.Preference -> HgConfirmDialog(
                title = "切换到「${request.preference.label}」？",
                message = buildString {
                    append(request.preference.description).append("。")
                    append("切换时这张卡会重新注册网络")
                    append(if (feedsHotspot) "，热点会断网几秒。" else "。")
                },
                confirmText = "切换",
                icon = LucideIcons.Signal,
                onConfirm = {
                    pending = null
                    actions.onSetPreference(sim, request.preference)
                },
                onDismiss = { pending = null },
            )

            is PendingSim.Default -> HgConfirmDialog(
                title = "改由${sim.carrierName}供网？",
                message = "切换数据卡要几秒钟，这期间连着热点的设备会短暂断网。",
                confirmText = "切换",
                icon = LucideIcons.CardSim,
                onConfirm = {
                    pending = null
                    actions.onSetDefault(sim)
                },
                onDismiss = { pending = null },
            )
        }
    }
}

@Composable
private fun SimCardView(
    sim: SimCard,
    soleCard: Boolean,
    busy: Set<SimBusy>,
    actions: SimActions,
    onRequest: (PendingSim) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = HgTheme.colors
    fun running(action: SimAction) = SimBusy(sim.subId, action) in busy
    // 这几个操作都在改同一张卡的联网状态，一次只该有一个在跑
    val anyRunning = busy.any { it.subId == sim.subId }

    HgCard(modifier = modifier, padding = PaddingValues(0.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // 头：运营商、制式、是不是数据卡；右边信号
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(sim.carrierName, style = HgTheme.type.h3, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sim.inService) {
                            Badge(
                                sim.generation.label,
                                tone = if (sim.generation == NetworkGeneration.NR) Tone.Info else Tone.Neutral,
                            )
                        } else {
                            Badge("无服务", tone = Tone.Warning)
                        }
                        if (sim.isDefaultData) Badge("供网中", tone = Tone.Success)
                    }
                    Text(
                        text = buildString {
                            append("卡槽 ").append(sim.slotIndex + 1)
                            if (sim.radioSummary.isNotBlank()) append(" · ").append(sim.radioSummary)
                        },
                        style = HgTheme.type.caption,
                        color = c.text3,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SignalBars(if (sim.inService) sim.signalLevel else 0)
                    Text(
                        text = if (!sim.inService) "没信号" else sim.signalDbm?.let { "$it dBm" } ?: sim.signalLabel,
                        style = HgTheme.type.micro,
                        color = c.text3,
                    )
                }
            }

            // 出问题时的解法，最要紧的放最前
            when {
                sim.breached -> Banner(
                    title = "到上限了，这张卡已断网",
                    message = "热点还开着，设备仍在局域网里，只是没有外网。",
                    tone = Tone.Danger,
                    actionText = "先恢复上网",
                    onAction = { actions.onRestore(sim) },
                    actionLoading = running(SimAction.Restore),
                    actionEnabled = !anyRunning,
                )

                sim.radioDegraded -> Banner(
                    title = "可用制式不全，信号会吃亏",
                    message = "现在只开着 ${sim.radioSummary}，比出厂配置少，主用制式一弱就没处退。",
                    tone = Tone.Warning,
                    actionText = "补回制式",
                    onAction = { actions.onRepair(sim) },
                    actionLoading = running(SimAction.RepairRadio),
                    actionEnabled = !anyRunning,
                )

                sim.weakOn5g -> Banner(
                    title = "5G 信号到这里已经很弱",
                    message = "挪个位置通常比换制式管用；挪不了的话，锁 4G 会更稳。",
                    tone = Tone.Warning,
                    actionText = "锁定 4G",
                    onAction = { onRequest(PendingSim.Preference(sim, NetworkPreference.LTE_ONLY)) },
                    actionLoading = running(SimAction.Preference),
                    actionEnabled = !anyRunning,
                )
            }

            UsageBlock(sim, onEditQuota = { actions.onEditQuota(sim) })
        }

        HgDivider()

        Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            ControlRow(title = "网络", subtitle = sim.preference.description) {
                if (running(SimAction.Preference)) Spinner(c.accent, size = 16.dp)
                HgSegmented(
                    options = NetworkPreference.entries,
                    selected = sim.preference,
                    onSelect = { onRequest(PendingSim.Preference(sim, it)) },
                    label = { if (it == NetworkPreference.PREFER_5G) "5G 优先" else "仅 4G" },
                    height = 34.dp,
                    enabled = !anyRunning,
                    modifier = Modifier.width(168.dp),
                )
            }
            HgDivider()
            ControlRow(
                title = "移动数据",
                subtitle = when {
                    sim.breached -> "超限后自动断开"
                    sim.dataEnabled -> "开着"
                    else -> "关着，这张卡不用流量"
                },
            ) {
                if (running(SimAction.Data)) Spinner(c.accent, size = 16.dp)
                HgSwitch(
                    checked = sim.dataEnabled,
                    onCheckedChange = { onRequest(PendingSim.Data(sim, it)) },
                    enabled = !anyRunning && !sim.breached,
                )
            }
            if (!soleCard && !sim.isDefaultData) {
                HgDivider()
                ControlRow(title = "给热点供网", subtitle = "现在用的是另一张卡") {
                    HgButton(
                        text = "设为数据卡",
                        onClick = { onRequest(PendingSim.Default(sim)) },
                        style = HgButtonStyle.Tonal,
                        size = HgButtonSize.Small,
                        loading = running(SimAction.DefaultData),
                        enabled = !anyRunning,
                    )
                }
            }
        }

        HgDivider()

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HgButton(
                text = if (sim.quotaEnabled) "流量上限" else "设流量上限",
                onClick = { actions.onEditQuota(sim) },
                style = HgButtonStyle.Ghost,
                size = HgButtonSize.Small,
                icon = LucideIcons.Gauge,
                modifier = Modifier.weight(1f),
                fill = true,
            )
            HgButton(
                text = "校准用量",
                onClick = { actions.onEditUsage(sim) },
                style = HgButtonStyle.Ghost,
                size = HgButtonSize.Small,
                icon = LucideIcons.Pencil,
                modifier = Modifier.weight(1f),
                fill = true,
            )
        }
    }
}

/** 用量：左边圆环，右边数字和周期。 */
@Composable
private fun UsageBlock(sim: SimCard, onEditQuota: () -> Unit) {
    val c = HgTheme.colors
    val ringColor = when {
        sim.breached -> c.danger
        sim.usedRatio >= 0.8f -> c.warning
        else -> c.accent
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        RingProgress(
            progress = if (sim.quotaEnabled) sim.usedRatio else 0f,
            size = 108.dp,
            stroke = 10.dp,
            color = ringColor,
            modifier = Modifier.pressable(pressedScale = 0.96f, onClick = onEditQuota),
        ) {
            if (sim.quotaEnabled) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${(sim.usedRatio * 100).toInt()}%",
                        style = HgTheme.type.metric,
                        color = if (sim.usedRatio >= 0.8f) ringColor else c.text,
                    )
                    Text("已用", style = HgTheme.type.micro, color = c.text3)
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(LucideIcons.Gauge, contentDescription = null, tint = c.text4, modifier = Modifier.size(20.dp))
                    Text("未设上限", style = HgTheme.type.micro, color = c.text3)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("本周期已用", style = HgTheme.type.captionStrong, color = c.text3)
            val used = bytesMeasure(sim.consumedBytes)
            Row(verticalAlignment = Alignment.Bottom) {
                RollingNumber(
                    text = used.value,
                    value = sim.consumedBytes.toDouble(),
                    style = HgTheme.type.metric.copy(fontSize = HgTheme.type.h1.fontSize),
                    color = c.text,
                )
                Text(used.unit, style = HgTheme.type.calloutStrong, color = c.text3, modifier = Modifier.padding(start = 3.dp, bottom = 3.dp))
            }
            if (sim.quotaEnabled) {
                Text(
                    "上限 ${formatLimit(sim.limitBytes)} · 还剩 ${formatBytes(sim.remainingBytes)}",
                    style = HgTheme.type.caption,
                    color = c.text2,
                )
            }
            if (sim.periodStartAt > 0) {
                Text(
                    text = if (sim.periodEndAt > 0) {
                        "${formatDate(sim.periodStartAt)} – ${formatDate(sim.periodEndAt)}"
                    } else {
                        "从 ${formatDate(sim.periodStartAt)} 起"
                    },
                    style = HgTheme.type.caption,
                    color = c.text4,
                )
            }
        }
    }
}

@Composable
private fun ControlRow(
    title: String,
    subtitle: String?,
    content: @Composable () -> Unit,
) {
    val c = HgTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = HgTheme.type.body, color = c.text)
            if (subtitle != null) Text(subtitle, style = HgTheme.type.caption, color = c.text3)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}
