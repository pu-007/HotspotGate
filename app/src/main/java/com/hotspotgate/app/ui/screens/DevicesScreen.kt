package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.ui.components.Badge
import com.hotspotgate.app.ui.components.Banner
import com.hotspotgate.app.ui.components.DeviceAvatar
import com.hotspotgate.app.ui.components.EmptyState
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgDivider
import com.hotspotgate.app.ui.components.HgSegmented
import com.hotspotgate.app.ui.components.HgTextField
import com.hotspotgate.app.ui.components.SlidingRows
import com.hotspotgate.app.ui.components.Tone
import com.hotspotgate.app.ui.components.entrance
import com.hotspotgate.app.ui.components.pressHighlight
import com.hotspotgate.app.ui.components.rememberEntranceClock
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgSpace
import com.hotspotgate.app.ui.theme.HgTheme

enum class DeviceFilter { Online, All }

@Composable
fun DevicesScreen(
    state: GateState,
    /** 在线设备，已经按粘滞规则排好。 */
    online: List<ClientDevice>,
    allDevices: List<DeviceProfile>,
    filter: DeviceFilter,
    onFilterChange: (DeviceFilter) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenDevice: (String) -> Unit,
    onOpenShare: () -> Unit,
) {
    val clock = rememberEntranceClock()
    val onlineMacs = state.clients.mapNotNull { it.mac }.toSet()
    var query by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(HgSpace.cardGap),
    ) {
        item(key = "header") {
            PageHeader(
                title = "设备",
                subtitle = when {
                    allDevices.isEmpty() -> "${online.size} 台在线"
                    else -> "${online.size} 台在线 · 连过 ${allDevices.size} 台"
                },
                modifier = Modifier.entrance(clock, 0),
            )
        }

        item(key = "filter") {
            HgSegmented(
                options = DeviceFilter.entries,
                selected = filter,
                onSelect = onFilterChange,
                label = {
                    when (it) {
                        DeviceFilter.Online -> "在线 ${online.size}"
                        DeviceFilter.All -> if (allDevices.isEmpty()) "全部" else "全部 ${allDevices.size}"
                    }
                },
                modifier = Modifier.entrance(clock, 1),
            )
        }

        when (filter) {
            DeviceFilter.Online -> {
                if (online.isNotEmpty() && !state.traffic.perClientAvailable) {
                    item(key = "offload") {
                        Banner(
                            title = "分设备网速暂时看不到",
                            message = "系统的转发加速绕过了统计，总流量照常。想看每台设备的网速，去设置里打开「精确分设备流量」。",
                            tone = Tone.Info,
                        )
                    }
                }
                item(key = "online-list") {
                    HgCard(padding = PaddingValues(vertical = 6.dp), modifier = Modifier.entrance(clock, 2)) {
                        if (online.isEmpty()) {
                            EmptyState(
                                icon = if (state.status.enabled) LucideIcons.Wifi else LucideIcons.WifiOff,
                                title = if (state.status.enabled) "还没有设备连接" else "热点关着",
                                message = if (state.status.enabled) "让对方扫一下二维码就能加入" else "开启热点后，连进来的设备会出现在这里",
                                action = if (state.status.enabled) {
                                    {
                                        HgButton(
                                            text = "显示二维码",
                                            onClick = onOpenShare,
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
                            SlidingRows(online, keyOf = { it.id }) { index, client ->
                                DeviceRow(
                                    client = client,
                                    onClick = { client.mac?.let(onOpenDevice) },
                                    divider = index > 0,
                                )
                            }
                        }
                    }
                }
            }

            DeviceFilter.All -> {
                item(key = "search") {
                    HgTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "搜索名字、型号、IP 或 MAC",
                        leadingIcon = LucideIcons.Search,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }
                val needle = query.trim().lowercase()
                val matched = allDevices
                    .filter { profile ->
                        needle.isEmpty() || listOfNotNull(
                            profile.displayName,
                            profile.modelIdentifier,
                            profile.lastIp,
                            profile.mac,
                            profile.groupName,
                            profile.kind.displayName,
                        ).any { it.lowercase().contains(needle) } ||
                            profile.tagList.any { it.lowercase().contains(needle) }
                    }
                    // 在线的排前面，其余按最后在线时间
                    .sortedWith(compareByDescending<DeviceProfile> { it.mac in onlineMacs }.thenByDescending { it.lastSeenAt })

                item(key = "all-list") {
                    HgCard(padding = PaddingValues(vertical = 6.dp)) {
                        if (matched.isEmpty()) {
                            EmptyState(
                                icon = LucideIcons.Search,
                                title = if (allDevices.isEmpty()) "还没有连过设备" else "没找到",
                                message = if (allDevices.isEmpty()) "设备连上热点之后，这里会记住它们" else "换个关键词试试",
                            )
                        } else {
                            matched.forEachIndexed { index, profile ->
                                key(profile.mac) {
                                    ProfileRow(
                                        profile = profile,
                                        online = profile.mac in onlineMacs,
                                        divider = index > 0,
                                        onClick = { onOpenDevice(profile.mac) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 「全部」里的一行：在线的标绿，离线的写上次什么时候在；右侧是累计用量。 */
@Composable
private fun ProfileRow(profile: DeviceProfile, online: Boolean, divider: Boolean, onClick: () -> Unit) {
    val c = HgTheme.colors
    Column(Modifier.fillMaxWidth()) {
        if (divider) HgDivider(inset = 74.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressHighlight(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DeviceAvatar(profile.kind, size = 42.dp, online = online)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        profile.displayName,
                        style = HgTheme.type.bodyStrong,
                        color = if (online) c.text else c.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (online) Badge("在线", tone = Tone.Success)
                }
                Text(
                    text = if (online) {
                        listOfNotNull(profile.kind.displayName, profile.lastIp).joinToString(" · ")
                    } else {
                        "${profile.kind.displayName} · ${lastSeenLabel(profile.lastSeenAt)}"
                    },
                    style = HgTheme.type.caption,
                    color = c.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val lifetime = profile.totalRxBytes + profile.totalTxBytes
            if (lifetime > 0) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatBytes(lifetime), style = HgTheme.type.captionStrong.copy(fontFeatureSettings = "tnum"), color = c.text2)
                    Text("累计", style = HgTheme.type.micro, color = c.text4)
                }
            }
        }
    }
}
