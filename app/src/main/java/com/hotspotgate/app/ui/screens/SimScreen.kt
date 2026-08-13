package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.sim.NetworkGeneration
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimCard
import com.hotspotgate.app.ui.components.HgAlert
import com.hotspotgate.app.ui.components.HgBadge
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonVariant
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgCardHeader
import com.hotspotgate.app.ui.components.HgEmptyState
import com.hotspotgate.app.ui.components.HgSeparator
import com.hotspotgate.app.ui.components.HgTone
import com.hotspotgate.app.ui.SimAction
import com.hotspotgate.app.ui.SimBusy
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgTheme

@Composable
fun SimScreen(
    state: GateState,
    busy: Set<SimBusy>,
    onToggleData: (SimCard) -> Unit,
    onTogglePreference: (SimCard) -> Unit,
    onRepairRadio: (SimCard) -> Unit,
    onSetDefaultData: (SimCard) -> Unit,
    onEditQuota: (SimCard) -> Unit,
    onEditUsage: (SimCard) -> Unit,
    onRestoreData: (SimCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.sims.isEmpty()) {
            item {
                HgCard {
                    HgEmptyState(
                        title = "没有读到 SIM 卡",
                        description = "确认卡已插好，且应用已获得 root 权限。",
                        icon = {
                            Icon(
                                imageVector = LucideIcons.MonitorSmartphone,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                }
            }
            return@LazyColumn
        }

        items(state.sims) { sim ->
            SimCardItem(
                sim = sim,
                soleCard = state.sims.size == 1,
                busy = busy,
                onToggleData = { onToggleData(sim) },
                onTogglePreference = { onTogglePreference(sim) },
                onRepairRadio = { onRepairRadio(sim) },
                onSetDefaultData = { onSetDefaultData(sim) },
                onEditQuota = { onEditQuota(sim) },
                onEditUsage = { onEditUsage(sim) },
                onRestoreData = { onRestoreData(sim) },
            )
        }

        item {
            Text(
                text = "用量统计的是这张卡的全部移动数据，包含手机自己用掉的部分——" +
                    "运营商就是按整卡计费的。",
                style = HgTheme.typography.caption,
                color = HgTheme.colors.mutedForeground,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** LazyColumn 的 items 扩展，避免为一个列表单独引入 foundation.lazy.items。 */
private inline fun <T> androidx.compose.foundation.lazy.LazyListScope.items(
    list: List<T>,
    crossinline content: @Composable (T) -> Unit,
) = items(list.size) { index -> content(list[index]) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimCardItem(
    sim: SimCard,
    soleCard: Boolean,
    busy: Set<SimBusy>,
    onToggleData: () -> Unit,
    onTogglePreference: () -> Unit,
    onRepairRadio: () -> Unit,
    onSetDefaultData: () -> Unit,
    onEditQuota: () -> Unit,
    onEditUsage: () -> Unit,
    onRestoreData: () -> Unit,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    fun running(action: SimAction) = SimBusy(sim.subId, action) in busy
    // 这几个操作都在改同一张卡的联网状态，一次只该有一个在跑
    val anyRunning = busy.any { it.subId == sim.subId }

    HgCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sim.carrierName,
                        style = typography.cardTitle,
                        color = colors.foreground,
                    )
                    HgBadge(
                        text = sim.generation.label,
                        tone = if (sim.generation == NetworkGeneration.NR) HgTone.Success else HgTone.Neutral,
                    )
                    if (sim.isDefaultData) HgBadge(text = "数据卡", tone = HgTone.Neutral)
                    if (!sim.dataEnabled) HgBadge(text = "已断网", tone = HgTone.Danger)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SignalBars(sim.signalLevel)
                    Text(
                        text = buildString {
                            append(sim.signalLabel)
                            sim.signalDbm?.let { append(" · ").append(it).append(" dBm") }
                            append(" · 卡槽 ").append(sim.slotIndex + 1)
                        },
                        style = typography.caption,
                        color = colors.mutedForeground,
                    )
                }
            }
        }

        if (sim.breached) {
            Box(modifier = Modifier.padding(top = 12.dp)) {
                HgAlert(
                    title = "已达流量上限，这张卡已断网",
                    message = "热点还开着，设备仍在局域网内，只是没有外网。",
                    tone = HgTone.Danger,
                    actionText = "恢复上网",
                    onAction = onRestoreData,
                    actionLoading = running(SimAction.Restore),
                    actionEnabled = !anyRunning,
                )
            }
        }

        // 信号明显不对劲的两种情形，各自配一个能直接点的解法。
        // 制式缺失比 5G 弱信号更要紧——那是配置坏了，先说那个。
        when {
            sim.radioDegraded -> Box(modifier = Modifier.padding(top = 12.dp)) {
                HgAlert(
                    title = "可用制式不全，信号会吃亏",
                    message = "这张卡现在只开着 ${sim.radioSummary}，比出厂配置少。" +
                        "少了回落档位，主用制式一弱就没得退，信号和稳定性都会明显变差。",
                    tone = HgTone.Warning,
                    actionText = "补回制式",
                    onAction = onRepairRadio,
                    actionLoading = running(SimAction.RepairRadio),
                    actionEnabled = !anyRunning,
                )
            }

            sim.weakOn5g -> Box(modifier = Modifier.padding(top = 12.dp)) {
                HgAlert(
                    title = "5G 覆盖到这里已经很勉强",
                    message = "格数是按 dBm 统一算的，跟 4G 一把尺子，所以这一格是真弱——" +
                        "5G 基站密度本来就不如 4G。挪个位置通常比换制式管用；" +
                        "要是挪不了，锁 4G 会更稳一些。",
                    tone = HgTone.Warning,
                    actionText = "锁定 4G",
                    onAction = onTogglePreference,
                    actionLoading = running(SimAction.Preference),
                    actionEnabled = !anyRunning,
                )
            }
        }

        Column(modifier = Modifier.padding(top = 14.dp)) {
            HgSeparator()
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("本周期已用", style = typography.caption, color = colors.mutedForeground)
                    Text(
                        text = formatBytes(sim.consumedBytes),
                        style = typography.metric,
                        color = colors.foreground,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (sim.quotaEnabled) {
                        Text(
                            "上限 ${formatBytes(sim.limitBytes)}",
                            style = typography.caption,
                            color = colors.mutedForeground,
                        )
                        Text(
                            "剩余 ${formatBytes(sim.remainingBytes)}",
                            style = typography.caption,
                            color = colors.mutedForeground,
                        )
                    } else {
                        Text("未设置上限", style = typography.caption, color = colors.mutedForeground)
                    }
                }
            }

            if (sim.quotaEnabled) {
                QuotaBar(ratio = sim.usedRatio, breached = sim.breached)
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HgButton(
                text = "流量上限",
                onClick = onEditQuota,
                variant = HgButtonVariant.Outline,
                size = HgButtonSize.Small,
            )
            HgButton(
                text = if (sim.preference == NetworkPreference.PREFER_5G) "锁定 4G" else "恢复 5G",
                onClick = onTogglePreference,
                variant = HgButtonVariant.Outline,
                size = HgButtonSize.Small,
                enabled = !anyRunning,
                loading = running(SimAction.Preference),
            )
            if (!soleCard && !sim.isDefaultData) {
                HgButton(
                    text = "设为数据卡",
                    onClick = onSetDefaultData,
                    variant = HgButtonVariant.Outline,
                    size = HgButtonSize.Small,
                    enabled = !anyRunning,
                    loading = running(SimAction.DefaultData),
                )
            }
            if (!sim.breached) {
                HgButton(
                    text = if (sim.dataEnabled) "断开数据" else "开启数据",
                    onClick = onToggleData,
                    variant = HgButtonVariant.Outline,
                    size = HgButtonSize.Small,
                    enabled = !anyRunning,
                    loading = running(SimAction.Data),
                )
            }
            HgButton(
                text = "调整用量",
                onClick = onEditUsage,
                variant = HgButtonVariant.Ghost,
                size = HgButtonSize.Small,
            )
        }
    }
}

/** 四格信号条。用高度差表示强弱，比一串数字直观。 */
@Composable
private fun SignalBars(level: Int) {
    val colors = HgTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        (1..4).forEach { bar ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((4 + bar * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (bar <= level) colors.foreground else colors.border)
            )
        }
    }
}

@Composable
private fun QuotaBar(ratio: Float, breached: Boolean) {
    val colors = HgTheme.colors
    val fill = when {
        breached -> colors.destructive
        ratio >= 0.8f -> colors.warning
        else -> colors.foreground
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .height(6.dp)
            .clip(HgRadius.pill)
            .background(colors.muted)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(ratio.coerceIn(0f, 1f).coerceAtLeast(if (ratio > 0f) 0.02f else 0f))
                .height(6.dp)
                .clip(HgRadius.pill)
                .background(fill)
        )
    }
}
