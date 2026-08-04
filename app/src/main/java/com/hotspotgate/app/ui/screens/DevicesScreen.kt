package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.core.formatDuration
import com.hotspotgate.app.core.formatRate
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.ui.components.HgAlert
import com.hotspotgate.app.ui.components.HgBadge
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgCardHeader
import com.hotspotgate.app.ui.components.HgEmptyState
import com.hotspotgate.app.ui.components.HgSeparator
import com.hotspotgate.app.ui.components.HgStatusDot
import com.hotspotgate.app.ui.components.HgTone
import com.hotspotgate.app.ui.components.hgClickable
import com.hotspotgate.app.ui.icons.BrandIcons
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgTheme

@Composable
fun DevicesScreen(
    state: GateState,
    onEditDevice: (ClientDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clients = state.clients

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!state.status.enabled) {
            item {
                HgCard {
                    HgEmptyState(
                        title = "热点未开启",
                        description = "打开热点后，连入的设备会显示在这里。",
                        icon = {
                            Icon(
                                imageVector = LucideIcons.WifiOff,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                }
            }
            return@LazyColumn
        }

        if (clients.isNotEmpty() && !state.traffic.perClientAvailable) {
            item {
                HgAlert(
                    title = "分设备流量暂不可用",
                    message = "系统的转发硬件加速绕过了统计。想要精确到每台设备，可在设置里打开「精确分设备流量」。",
                    tone = HgTone.Warning,
                )
            }
        }

        item {
            HgCard(contentPadding = PaddingValues(top = 16.dp, bottom = 4.dp)) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HgCardHeader(
                        title = "已连接设备",
                        description = if (clients.isEmpty()) {
                            "暂时没有设备连入"
                        } else {
                            "当前 ${clients.size} 台在线"
                        },
                        trailing = {
                            HgBadge(
                                text = "每 ${state.config.refreshIntervalMs / 1000} 秒刷新",
                                tone = HgTone.Neutral,
                            )
                        },
                    )
                }

                if (clients.isEmpty()) {
                    HgEmptyState(
                        title = "还没有设备连接",
                        description = "让对方扫描概览页的二维码，或手动输入密码即可加入。",
                        icon = {
                            Icon(
                                imageVector = LucideIcons.MonitorSmartphone,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                    )
                } else {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        clients.forEachIndexed { index, client ->
                            if (index > 0) {
                                HgSeparator(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            DeviceRow(client, onEdit = { onEditDevice(client) })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DeviceRow(client: ClientDevice, onEdit: () -> Unit) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hgClickable(interactionSource = interaction, onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 品牌图标：一眼看出是苹果还是安卓，具体机型交给旁边的文字
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(HgRadius.xl)
                    .background(colors.muted)
                    .border(1.dp, colors.border, HgRadius.xl),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = BrandIcons.forKind(client.kind),
                    contentDescription = client.kind.displayName,
                    tint = colors.foreground,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = client.name ?: "未知设备",
                        style = typography.bodyMedium,
                        color = colors.foreground,
                    )
                    HgStatusDot(tone = if (client.online) HgTone.Success else HgTone.Neutral)
                }
                Text(
                    text = buildString {
                        append(client.kind.displayName)
                        client.modelIdentifier?.let { append(" · ").append(it) }
                        append(" · ").append(formatDuration(client.connectedMillis))
                    },
                    style = typography.caption,
                    color = colors.mutedForeground,
                )
            }

            Icon(
                imageVector = LucideIcons.Pencil,
                contentDescription = "编辑",
                tint = colors.mutedForeground,
                modifier = Modifier.size(15.dp),
            )
        }

        if (client.tags.isNotEmpty() || client.groupName != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                client.groupName?.let { HgBadge(text = it, tone = HgTone.Neutral) }
                client.tags.forEach { HgBadge(text = it, tone = HgTone.Neutral) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoChip(text = client.ip)
            client.mac?.let { MonoChip(text = it) }
        }

        // 累计流量给合计值，网速分上下行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TrafficCell(
                label = "流量消耗",
                value = if (client.trafficAvailable) {
                    formatBytes(client.rxBytes + client.txBytes)
                } else {
                    "暂不可用"
                },
                available = client.trafficAvailable,
                modifier = Modifier.weight(1f),
            )
            TrafficCell(
                label = "网速 ↓ / ↑",
                value = if (client.trafficAvailable) {
                    "${formatRate(client.rxRate)} / ${formatRate(client.txRate)}"
                } else {
                    "暂不可用"
                },
                available = client.trafficAvailable,
                modifier = Modifier.weight(1.4f),
            )
        }
    }
}

/** 等宽字体的小标签，用来展示 IP / MAC。 */
@Composable
private fun MonoChip(text: String) {
    Box(
        modifier = Modifier
            .clip(HgRadius.sm)
            .background(HgTheme.colors.muted)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = HgTheme.typography.mono.copy(fontSize = HgTheme.typography.caption.fontSize),
            color = HgTheme.colors.mutedForeground,
        )
    }
}

@Composable
private fun TrafficCell(
    label: String,
    value: String,
    available: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = HgTheme.typography.caption,
            color = HgTheme.colors.mutedForeground,
        )
        Text(
            text = value,
            style = HgTheme.typography.bodyMedium,
            color = if (available) HgTheme.colors.foreground else HgTheme.colors.mutedForeground,
        )
    }
}
