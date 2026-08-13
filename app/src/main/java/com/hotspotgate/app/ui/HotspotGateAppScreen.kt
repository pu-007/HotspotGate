package com.hotspotgate.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.ui.components.HgAlertDialog
import com.hotspotgate.app.ui.components.HgNavBar
import com.hotspotgate.app.ui.components.HgNavItem
import com.hotspotgate.app.ui.components.HgStatusDot
import com.hotspotgate.app.ui.components.HgTone
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.screens.DevicesScreen
import com.hotspotgate.app.ui.screens.OverviewScreen
import com.hotspotgate.app.ui.screens.SettingsScreen
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.delay

private val NAV_ITEMS = listOf(
    HgNavItem("概览", LucideIcons.Wifi),
    HgNavItem("设备", LucideIcons.MonitorSmartphone),
    HgNavItem("SIM", LucideIcons.Signal),
    HgNavItem("设置", LucideIcons.Settings),
)

@Composable
fun HotspotGateAppScreen(
    versionName: String,
    onCopyConnectionInfo: (HotspotConfig, String?) -> Unit,
    onShareQr: (HotspotConfig) -> Unit,
    viewModel: MainViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busySims by viewModel.busySims.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var confirmDisable by remember { mutableStateOf(false) }
    var editingDevice by remember { mutableStateOf<com.hotspotgate.app.data.ClientDevice?>(null) }
    var quotaSim by remember { mutableStateOf<com.hotspotgate.app.sim.SimCard?>(null) }
    var usageSim by remember { mutableStateOf<com.hotspotgate.app.sim.SimCard?>(null) }
    val colors = HgTheme.colors

    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                title = NAV_ITEMS[selectedTab].label,
                enabled = state.status.enabled,
                busy = state.status.busy,
                modifier = Modifier.statusBarsPadding(),
            )

            Box(modifier = Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> OverviewScreen(
                        state = state,
                        onEnable = viewModel::enableHotspot,
                        onRequestDisable = { confirmDisable = true },
                        onRetryRoot = viewModel::retryRoot,
                        onDismissError = viewModel::clearError,
                        onCopyConnectionInfo = {
                            onCopyConnectionInfo(
                                state.config,
                                state.status.webUrl(state.config.webPort),
                            )
                        },
                        onShareQr = { onShareQr(state.config) },
                    )

                    1 -> DevicesScreen(state = state, onEditDevice = { editingDevice = it })

                    2 -> com.hotspotgate.app.ui.screens.SimScreen(
                        state = state,
                        busy = busySims,
                        onToggleData = { viewModel.toggleSimData(it.subId, !it.dataEnabled) },
                        onTogglePreference = { sim ->
                            val next =
                                if (sim.preference == com.hotspotgate.app.sim.NetworkPreference.PREFER_5G) {
                                    com.hotspotgate.app.sim.NetworkPreference.LTE_ONLY
                                } else {
                                    com.hotspotgate.app.sim.NetworkPreference.PREFER_5G
                                }
                            viewModel.toggleSimPreference(sim.subId, sim.slotIndex, next)
                        },
                        // 重新下发当前偏好即可——基准取的是出厂默认，缺的制式顺带就补回来了
                        onRepairRadio = { sim ->
                            viewModel.repairSimRadio(sim.subId, sim.slotIndex, sim.preference)
                        },
                        onSetDefaultData = { viewModel.setDefaultDataSim(it.subId) },
                        onEditQuota = { quotaSim = it },
                        onEditUsage = { usageSim = it },
                        onRestoreData = { viewModel.restoreSimData(it.subId) },
                    )

                    3 -> draft?.let { current ->
                        SettingsScreen(
                            state = state,
                            draft = current,
                            versionName = versionName,
                            onDraftChange = viewModel::updateDraft,
                            onSave = viewModel::saveDraft,
                            onResetDraft = viewModel::resetDraft,
                            onResetQuota = viewModel::resetQuota,
                            onRestoreMobileData = viewModel::restoreMobileData,
                            onSaveWebAuth = viewModel::saveWebAuth,
                        )
                    }
                }
            }

            HgNavBar(
                items = NAV_ITEMS,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.navigationBarsPadding(),
            )
        }

        Toast(
            message = message,
            onDismiss = viewModel::consumeMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 74.dp, start = 16.dp, end = 16.dp),
        )
    }

    usageSim?.let { sim ->
        com.hotspotgate.app.ui.components.HgSimUsageDialog(
            sim = sim,
            onDismiss = { usageSim = null },
            onSave = { bytes -> viewModel.setSimUsage(sim.subId, bytes) },
        )
    }

    quotaSim?.let { sim ->
        com.hotspotgate.app.ui.components.HgSimQuotaDialog(
            sim = sim,
            onDismiss = { quotaSim = null },
            onSave = { enabled, limit, period, resetDay ->
                viewModel.saveSimQuota(sim.subId, enabled, limit, period, resetDay)
            },
        )
    }

    editingDevice?.let { device ->
        com.hotspotgate.app.ui.components.HgDeviceEditDialog(
            client = device,
            onDismiss = { editingDevice = null },
            onSave = { nickname, tags, group ->
                device.mac?.let { viewModel.saveDeviceProfile(it, nickname, tags, group) }
            },
        )
    }

    // 关闭热点是破坏性操作，必须先确认（需求 F-14）
    if (confirmDisable) {
        HgAlertDialog(
            title = "确定关闭热点？",
            message = "关闭热点将断开所有已连接设备，Web 后台也将不可访问。",
            confirmText = "关闭热点",
            destructive = true,
            confirmLoading = state.status.busy,
            onConfirm = {
                confirmDisable = false
                viewModel.disableHotspot()
            },
            onDismiss = { confirmDisable = false },
        )
    }
}

@Composable
private fun TopBar(
    title: String,
    enabled: Boolean,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = HgTheme.colors

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(text = title, style = HgTheme.typography.title, color = colors.foreground)
            Text(
                text = "HotspotGate · 热点门",
                style = HgTheme.typography.caption,
                color = colors.mutedForeground,
            )
        }

        Row(
            modifier = Modifier
                .clip(HgRadius.pill)
                .background(colors.card)
                .border(1.dp, colors.border, HgRadius.pill)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HgStatusDot(
                tone = when {
                    busy -> HgTone.Warning
                    enabled -> HgTone.Success
                    else -> HgTone.Neutral
                }
            )
            Text(
                text = when {
                    busy -> "切换中"
                    enabled -> "运行中"
                    else -> "已关闭"
                },
                style = HgTheme.typography.caption,
                color = colors.foreground,
            )
        }
    }
}

/** 底部浮出的轻量提示，替代 Material 的 Snackbar。 */
@Composable
private fun Toast(
    message: UiMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HgTheme.colors

    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(2600)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        val current = message ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(HgRadius.xl)
                .background(colors.card)
                .border(1.dp, colors.border, HgRadius.xl)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            HgStatusDot(tone = if (current.isError) HgTone.Danger else HgTone.Success)
            Text(
                text = current.text,
                style = HgTheme.typography.small,
                color = colors.foreground,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
