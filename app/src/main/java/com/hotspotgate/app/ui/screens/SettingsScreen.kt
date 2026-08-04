package com.hotspotgate.app.ui.screens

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.data.Band
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.SecurityType
import com.hotspotgate.app.ui.components.HgAlert
import com.hotspotgate.app.ui.components.HgAlertDialog
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonVariant
import com.hotspotgate.app.ui.components.HgCard
import com.hotspotgate.app.ui.components.HgCardHeader
import com.hotspotgate.app.ui.components.HgInfoRow
import com.hotspotgate.app.ui.components.HgInput
import com.hotspotgate.app.ui.components.HgPasswordInput
import com.hotspotgate.app.ui.components.HgSelect
import com.hotspotgate.app.ui.components.HgSeparator
import com.hotspotgate.app.ui.components.HgTone
import com.hotspotgate.app.ui.theme.HgTheme
import com.hotspotgate.app.ui.components.HgSwitchRow

/** 配额输入框以 GB 为单位，内部一律按字节存。 */
private const val BYTES_PER_GB = 1024L * 1024 * 1024

/** 刷新间隔的可选档位。 */
private val REFRESH_OPTIONS = listOf(2_000L, 3_000L, 5_000L, 10_000L)

@Composable
fun SettingsScreen(
    state: GateState,
    draft: HotspotConfig,
    versionName: String,
    onDraftChange: ((HotspotConfig) -> HotspotConfig) -> Unit,
    onSave: (restartHotspot: Boolean) -> Unit,
    onResetDraft: () -> Unit,
    onResetQuota: () -> Unit,
    onRestoreMobileData: () -> Unit,
    onSaveWebAuth: (enabled: Boolean, username: String, password: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val saved = state.config
    var passwordRevealed by remember { mutableStateOf(false) }
    var restartPrompt by remember { mutableStateOf(false) }

    // 只有这几项变化才需要重启热点；开机自启之类的改完立即生效。
    val hotspotFieldsChanged = draft.ssid != saved.ssid ||
        draft.password != saved.password ||
        draft.security != saved.security ||
        draft.band != saved.band
    val anythingChanged = draft != saved
    val validationError = draft.validate()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            HgCard {
                HgCardHeader(title = "热点", description = "修改后需要重启热点才会生效")

                Column(
                    modifier = Modifier.padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HgInput(
                        value = draft.ssid,
                        onValueChange = { value -> onDraftChange { it.copy(ssid = value) } },
                        label = "网络名称（SSID）",
                        placeholder = "HotspotGate",
                        errorText = "SSID 不能为空".takeIf { draft.ssid.isBlank() },
                    )

                    HgSelect(
                        value = draft.security,
                        options = SecurityType.entries,
                        onValueChange = { value -> onDraftChange { it.copy(security = value) } },
                        labelOf = { it.label },
                        label = "加密方式",
                        helperText = "本机支持 WPA3（SAE）。老设备连不上时改用 WPA2。",
                    )

                    if (draft.security.needsPassword) {
                        HgPasswordInput(
                            value = draft.password,
                            onValueChange = { value -> onDraftChange { it.copy(password = value) } },
                            revealed = passwordRevealed,
                            onRevealChange = { passwordRevealed = it },
                            label = "密码",
                            helperText = "8–63 位",
                            errorText = "密码至少 8 位".takeIf {
                                draft.password.isNotEmpty() && draft.password.length < 8
                            },
                        )
                    }

                    HgSelect(
                        value = draft.band,
                        options = Band.entries,
                        onValueChange = { value -> onDraftChange { it.copy(band = value) } },
                        labelOf = { it.label },
                        label = "频段",
                    )
                }
            }
        }

        item {
            HgCard {
                HgCardHeader(title = "启动与保活")

                Column(modifier = Modifier.padding(top = 6.dp)) {
                    HgSwitchRow(
                        title = "开机自启",
                        description = "手机启动后自动拉起 HotspotGate 服务",
                        checked = draft.autoStartOnBoot,
                        onCheckedChange = { value ->
                            onDraftChange { it.copy(autoStartOnBoot = value) }
                        },
                    )
                    HgSeparator()
                    HgSwitchRow(
                        title = "自动开启热点",
                        description = "服务启动后立即打开热点",
                        checked = draft.autoEnableHotspot,
                        onCheckedChange = { value ->
                            onDraftChange { it.copy(autoEnableHotspot = value) }
                        },
                    )
                    HgSeparator()
                    HgSwitchRow(
                        title = "掉线自动恢复",
                        description = "热点被系统关掉时自动重开。你自己关闭的热点不会被拉起。",
                        checked = draft.keepHotspotAlive,
                        onCheckedChange = { value ->
                            onDraftChange { it.copy(keepHotspotAlive = value) }
                        },
                    )
                }
            }
        }

        item {
            HgCard {
                HgCardHeader(title = "Web 后台与统计")

                Column(
                    modifier = Modifier.padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HgInput(
                        value = draft.webPort.toString(),
                        onValueChange = { value ->
                            val port = value.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0
                            onDraftChange { it.copy(webPort = port) }
                        },
                        label = "Web 端口",
                        placeholder = "8080",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        helperText = "1024–65535。端口被占用时这里换一个即可。",
                        errorText = "端口需在 1024–65535 之间".takeIf { draft.webPort !in 1024..65535 },
                    )

                    HgSelect(
                        value = draft.refreshIntervalMs,
                        options = REFRESH_OPTIONS,
                        onValueChange = { value ->
                            onDraftChange { it.copy(refreshIntervalMs = value) }
                        },
                        labelOf = { "${it / 1000} 秒" },
                        label = "刷新间隔",
                        helperText = "设备列表与流量的采样频率",
                    )

                    HgSwitchRow(
                        title = "精确分设备流量",
                        description = "关闭系统转发加速换取逐台统计。会略微降低转发性能与续航。",
                        checked = draft.preciseClientTraffic,
                        onCheckedChange = { value ->
                            onDraftChange { it.copy(preciseClientTraffic = value) }
                        },
                    )
                }
            }
        }

        item {
            WebAuthCard(
                enabled = state.config.webAuthEnabled,
                username = state.config.webAuthUsername,
                hasPassword = state.config.webAuthHash.isNotEmpty(),
                onSave = onSaveWebAuth,
            )
        }

        item {
            HgCard {
                HgCardHeader(
                    title = "流量上限",
                    description = "统计经热点转发的总量。达到上限后自动关闭移动数据，热点不断。",
                )

                Column(modifier = Modifier.padding(top = 6.dp)) {
                    HgSwitchRow(
                        title = "启用流量上限",
                        description = "超出后自动断开移动数据，避免话费超支",
                        checked = draft.quotaEnabled,
                        onCheckedChange = { value ->
                            onDraftChange { it.copy(quotaEnabled = value) }
                        },
                    )

                    if (draft.quotaEnabled) {
                        HgSeparator()
                        Column(
                            modifier = Modifier.padding(top = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            HgInput(
                                value = (draft.quotaLimitBytes / BYTES_PER_GB).toString(),
                                onValueChange = { value ->
                                    val gb = value.filter { it.isDigit() }.take(5).toLongOrNull() ?: 0L
                                    onDraftChange { it.copy(quotaLimitBytes = gb * BYTES_PER_GB) }
                                },
                                label = "上限（GB）",
                                placeholder = "80",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                errorText = "请填写大于 0 的数字".takeIf { draft.quotaLimitBytes <= 0 },
                            )

                            HgSelect(
                                value = draft.quotaPeriod,
                                options = QuotaPeriod.entries,
                                onValueChange = { value ->
                                    onDraftChange { it.copy(quotaPeriod = value) }
                                },
                                labelOf = { it.label },
                                label = "统计周期",
                            )

                            if (draft.quotaPeriod == QuotaPeriod.MONTHLY) {
                                HgSelect(
                                    value = draft.quotaResetDay,
                                    options = (1..28).toList(),
                                    onValueChange = { value ->
                                        onDraftChange { it.copy(quotaResetDay = value) }
                                    },
                                    labelOf = { "每月 $it 号" },
                                    label = "重置日",
                                    helperText = "设成运营商的账单日，用量口径才对得上",
                                )
                            }
                        }

                        state.quota?.let { quota ->
                            Column(modifier = Modifier.padding(top = 14.dp)) {
                                HgSeparator()
                                HgInfoRow(
                                    label = "本周期已用",
                                    value = "${formatBytes(quota.consumedBytes)} / ${formatBytes(quota.limitBytes)}",
                                )
                                HgInfoRow(label = "剩余", value = formatBytes(quota.remainingBytes))
                                if (quota.breached) {
                                    HgAlert(
                                        title = "已达上限，移动数据已关闭",
                                        message = "热点还开着，设备仍在局域网内，只是没有外网。",
                                        tone = HgTone.Danger,
                                        actionText = "恢复上网",
                                        onAction = onRestoreMobileData,
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HgButton(
                                        text = "重置本周期用量",
                                        onClick = onResetQuota,
                                        variant = HgButtonVariant.Outline,
                                        size = com.hotspotgate.app.ui.components.HgButtonSize.Small,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            HgCard {
                HgCardHeader(title = "关于")
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HgInfoRow(label = "版本", value = versionName)
                    HgSeparator()
                    HgInfoRow(
                        label = "Root 状态",
                        value = if (state.status.rootAvailable) "已授权" else "未获得",
                    )
                    HgSeparator()
                    HgInfoRow(
                        label = "AP 网卡",
                        value = state.status.interfaceName ?: "—",
                        mono = true,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HgButton(
                    text = "放弃修改",
                    onClick = onResetDraft,
                    variant = HgButtonVariant.Outline,
                    enabled = anythingChanged,
                    modifier = Modifier.weight(1f),
                    fillMaxWidth = true,
                )
                HgButton(
                    text = "保存",
                    onClick = {
                        // 热点开着且改了热点参数时，问一句要不要立刻重启（需求 4.4）
                        if (hotspotFieldsChanged && state.status.enabled) {
                            restartPrompt = true
                        } else {
                            onSave(false)
                        }
                    },
                    enabled = anythingChanged && validationError == null,
                    modifier = Modifier.weight(1f),
                    fillMaxWidth = true,
                )
            }
        }

        validationError?.let { error ->
            item {
                Text(
                    text = error,
                    style = com.hotspotgate.app.ui.theme.HgTheme.typography.caption,
                    color = com.hotspotgate.app.ui.theme.HgTheme.colors.destructive,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                )
            }
        }

        item { Box(Modifier.size(4.dp)) }
    }

    if (restartPrompt) {
        HgAlertDialog(
            title = "立即重启热点？",
            message = "新的 SSID 或密码需要重启热点才会生效。重启期间已连接的设备会短暂断开。",
            confirmText = "保存并重启",
            dismissText = "只保存",
            onConfirm = {
                restartPrompt = false
                onSave(true)
            },
            onDismiss = {
                restartPrompt = false
                onSave(false)
            },
        )
    }
}

/**
 * Web 后台的访问控制。
 *
 * 独立于页面顶部那份「草稿 + 保存」：密码是**只写**的，回显不了，
 * 混进草稿里会让「保存设置」这个动作偷偷带上改密码的副作用。
 * 这张卡自己管自己的输入和保存。
 */
@Composable
private fun WebAuthCard(
    enabled: Boolean,
    username: String,
    hasPassword: Boolean,
    onSave: (enabled: Boolean, username: String, password: String?) -> Unit,
) {
    val colors = HgTheme.colors

    var wantEnabled by remember(enabled) { mutableStateOf(enabled) }
    var name by remember(username) { mutableStateOf(username) }
    var password by remember(enabled, username) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val needsFirstPassword = wantEnabled && !hasPassword && password.isEmpty()
    val passwordTooShort = password.isNotEmpty() && password.length < MIN_WEB_PASSWORD
    val nameEmpty = wantEnabled && name.isBlank()
    val changed = wantEnabled != enabled || name.trim() != username || password.isNotEmpty()
    val canSave = changed && !needsFirstPassword && !passwordTooShort && !nameEmpty

    HgCard {
        HgCardHeader(
            title = "Web 后台访问控制",
            description = "开启后，打开后台要先登录。改动会让所有已登录的浏览器重新登录。",
        )

        Column(modifier = Modifier.padding(top = 6.dp)) {
            HgSwitchRow(
                title = "需要登录",
                description = "关着的话，连上热点的人都能打开后台、改你的 SSID 和密码",
                checked = wantEnabled,
                onCheckedChange = { wantEnabled = it },
            )

            if (!enabled) {
                Box(modifier = Modifier.padding(top = 12.dp)) {
                    HgAlert(
                        message = "后台目前没有登录保护。连上这个热点的任何人都能打开它。",
                        tone = HgTone.Warning,
                    )
                }
            }

            if (wantEnabled) {
                HgSeparator()
                Column(
                    modifier = Modifier.padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HgInput(
                        value = name,
                        onValueChange = { name = it.filter { ch -> !ch.isWhitespace() }.take(32) },
                        label = "用户名",
                        placeholder = "admin",
                        errorText = "用户名不能为空".takeIf { nameEmpty },
                    )

                    HgPasswordInput(
                        value = password,
                        onValueChange = { password = it.take(64) },
                        revealed = showPassword,
                        onRevealChange = { showPassword = it },
                        label = "密码",
                        placeholder = if (hasPassword) "留空则不修改" else "至少 $MIN_WEB_PASSWORD 位",
                        helperText = when {
                            hasPassword -> "已设置过密码，留空保存即保持不变"
                            else -> "至少 $MIN_WEB_PASSWORD 位"
                        },
                        errorText = when {
                            passwordTooShort -> "密码至少 $MIN_WEB_PASSWORD 位"
                            needsFirstPassword -> "第一次启用要先设一个密码"
                            else -> null
                        },
                    )

                    Text(
                        text = "密码只存不可逆的哈希，忘了就只能在这里重设。" +
                            "连续输错 5 次会锁定 5 分钟。",
                        style = HgTheme.typography.caption,
                        color = colors.mutedForeground,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                HgButton(
                    text = "保存",
                    enabled = canSave,
                    onClick = {
                        onSave(wantEnabled, name.trim(), password.takeIf { it.isNotEmpty() })
                        password = ""
                    },
                )
            }
        }
    }
}

/** 与 HotspotManager 里的校验保持一致。 */
private const val MIN_WEB_PASSWORD = 8
