package com.hotspotgate.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.hotspot.HotspotManager
import com.hotspotgate.app.ui.components.HgConfirmDialog
import com.hotspotgate.app.ui.components.HgNavBar
import com.hotspotgate.app.ui.components.NavItem
import com.hotspotgate.app.ui.components.StickyOrder
import com.hotspotgate.app.ui.components.ToastHost
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.screens.DeviceFilter
import com.hotspotgate.app.ui.screens.DeviceSheet
import com.hotspotgate.app.ui.screens.DevicesScreen
import com.hotspotgate.app.ui.screens.OverviewActions
import com.hotspotgate.app.ui.screens.OverviewScreen
import com.hotspotgate.app.ui.screens.SettingsActions
import com.hotspotgate.app.ui.screens.SettingsPage
import com.hotspotgate.app.ui.screens.SettingsScreen
import com.hotspotgate.app.ui.screens.ShareScreen
import com.hotspotgate.app.ui.screens.SimActions
import com.hotspotgate.app.ui.screens.SimQuotaSheet
import com.hotspotgate.app.ui.screens.SimScreen
import com.hotspotgate.app.ui.screens.SimUsageSheet
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.launch

private const val TAB_OVERVIEW = 0
private const val TAB_DEVICES = 1
private const val TAB_SIM = 2
private const val TAB_SETTINGS = 3

private enum class HotspotConfirm { Disable, Restart }

@Composable
fun HotspotGateAppScreen(
    versionName: String,
    onCopy: (label: String, value: String) -> Unit,
    onShareQr: (HotspotConfig) -> Unit,
    viewModel: MainViewModel = viewModel(),
) {
    val c = HgTheme.colors
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busySims by viewModel.busySims.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val chart by viewModel.chart.collectAsStateWithLifecycle()

    // 在线设备的顺序全 App 共用一份：首页头像、首页列表、设备页对得上，切页回来也不重排
    val onlineOrder = remember { StickyOrder() }
    val onlineClients = remember(state.clients) { onlineOrder.sort(state.clients, { it.id }, { it.totalRate }) }

    var tab by rememberSaveable { mutableIntStateOf(TAB_OVERVIEW) }
    var settingsPage by rememberSaveable { mutableStateOf(SettingsPage.Main) }
    var deviceFilter by rememberSaveable { mutableStateOf(DeviceFilter.Online) }
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    var openDevice by rememberSaveable { mutableStateOf<String?>(null) }
    var quotaSim by rememberSaveable { mutableStateOf<Int?>(null) }
    var usageSim by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf<HotspotConfirm?>(null) }

    // 每个页签各记各的滚动位置，切走再切回来还在原处
    val listStates = listOf(
        rememberLazyListState(),
        rememberLazyListState(),
        rememberLazyListState(),
        rememberLazyListState(),
    )
    val scope = rememberCoroutineScope()

    BackHandler(enabled = shareOpen || (tab == TAB_SETTINGS && settingsPage != SettingsPage.Main) || tab != TAB_OVERVIEW) {
        when {
            shareOpen -> shareOpen = false
            tab == TAB_SETTINGS && settingsPage != SettingsPage.Main -> settingsPage = SettingsPage.Main
            else -> tab = TAB_OVERVIEW
        }
    }

    val copy: (String, String) -> Unit = { label, value ->
        onCopy(label, value)
        // Android 13 起系统复制时自己会弹提示，再弹一个就重复了
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            viewModel.post("已复制$label", isError = false)
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val pagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 8.dp, bottom = 28.dp)

    val navItems = listOf(
        NavItem("概览", LucideIcons.Gauge),
        NavItem("设备", LucideIcons.MonitorSmartphone, badge = state.clients.size.takeIf { it > 0 }?.toString()),
        NavItem("SIM", LucideIcons.CardSim),
        NavItem("设置", LucideIcons.Gear),
    )

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        (fadeIn(tween(240, delayMillis = 40)) + slideInVertically(tween(340)) { it / 40 }) togetherWith
                            fadeOut(tween(120))
                    },
                    label = "tab",
                ) { page ->
                    when (page) {
                        TAB_OVERVIEW -> OverviewScreen(
                            state = state,
                            clients = onlineClients,
                            chart = chart,
                            listState = listStates[TAB_OVERVIEW],
                            contentPadding = pagePadding,
                            actions = OverviewActions(
                                onEnable = viewModel::enableHotspot,
                                onRequestDisable = { confirm = HotspotConfirm.Disable },
                                onRequestRestart = { confirm = HotspotConfirm.Restart },
                                onRetryRoot = viewModel::retryRoot,
                                onDismissError = viewModel::clearError,
                                onOpenShare = { shareOpen = true },
                                onCopyAddress = { address -> copy("后台地址", "http://$address") },
                                onOpenDevices = {
                                    deviceFilter = DeviceFilter.Online
                                    tab = TAB_DEVICES
                                },
                                onOpenDevice = { client -> openDevice = client.mac },
                                onOpenSim = { tab = TAB_SIM },
                                onOpenAccessSettings = {
                                    settingsPage = SettingsPage.Main
                                    tab = TAB_SETTINGS
                                },
                                onSelectRange = viewModel::selectChartRange,
                            ),
                        )

                        TAB_DEVICES -> {
                            val allDevices by viewModel.allDevices.collectAsStateWithLifecycle()
                            DevicesScreen(
                                state = state,
                                online = onlineClients,
                                allDevices = allDevices,
                                filter = deviceFilter,
                                onFilterChange = { deviceFilter = it },
                                listState = listStates[TAB_DEVICES],
                                contentPadding = pagePadding,
                                onOpenDevice = { openDevice = it },
                                onOpenShare = { shareOpen = true },
                            )
                        }

                        TAB_SIM -> SimScreen(
                            state = state,
                            busy = busySims,
                            listState = listStates[TAB_SIM],
                            contentPadding = pagePadding,
                            actions = SimActions(
                                onSetData = { sim, enabled -> viewModel.toggleSimData(sim.subId, enabled) },
                                onSetPreference = { sim, pref -> viewModel.setSimPreference(sim.subId, sim.slotIndex, pref) },
                                onRepair = { sim -> viewModel.repairSimRadio(sim.subId, sim.slotIndex, sim.preference) },
                                onSetDefault = { sim -> viewModel.setDefaultDataSim(sim.subId) },
                                onRestore = { sim -> viewModel.restoreSimData(sim.subId) },
                                onEditQuota = { sim -> quotaSim = sim.subId },
                                onEditUsage = { sim -> usageSim = sim.subId },
                            ),
                        )

                        else -> SettingsScreen(
                            state = state,
                            page = settingsPage,
                            onNavigate = { settingsPage = it },
                            versionName = versionName,
                            saving = saving,
                            listState = listStates[TAB_SETTINGS],
                            contentPadding = pagePadding,
                            actions = SettingsActions(
                                onSaveHotspot = { config, restart, onDone -> viewModel.saveHotspot(config, restart, onDone) },
                                onUpdate = { success, transform -> viewModel.updateSettings(success, transform) },
                                onSetDomain = { enabled, domain, onDone -> viewModel.setLanDomain(enabled, domain, onDone) },
                                onSaveWebAuth = { enabled, name, password, onDone -> viewModel.saveWebAuth(enabled, name, password, onDone) },
                                onCopy = copy,
                                onRetryRoot = viewModel::retryRoot,
                            ),
                        )
                    }
                }
            }
            HgNavBar(
                items = navItems,
                selected = tab,
                onSelect = { index ->
                    if (index == tab) {
                        // 再点一次当前页签：回到顶部；设置的二级页则退回一级
                        if (index == TAB_SETTINGS && settingsPage != SettingsPage.Main) {
                            settingsPage = SettingsPage.Main
                        } else {
                            scope.launch { listStates[index].animateScrollToItem(0) }
                        }
                    } else {
                        tab = index
                    }
                },
            )
        }

        // 状态栏底下垫一层页面底色：内容是铺满全屏的，往上滚时不该从时间和信号图标底下穿过去。
        // 下沿再拖一小段渐变，滚上去的内容是慢慢隐没，而不是被一刀切掉
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(statusTop).background(c.bg))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Brush.verticalGradient(listOf(c.bg, c.bg.copy(alpha = 0f))))
            )
        }

        ToastHost(
            message = message,
            onDismiss = viewModel::consumeMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 80.dp, start = 20.dp, end = 20.dp),
        )

        AnimatedVisibility(
            visible = shareOpen,
            enter = fadeIn(tween(220)) + slideInVertically(tween(360)) { it / 8 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(260)) { it / 8 },
        ) {
            ShareScreen(
                state = state,
                onClose = { shareOpen = false },
                onShareQr = onShareQr,
                onCopy = copy,
            )
        }
    }

    openDevice?.let { mac ->
        DeviceSheet(
            mac = mac,
            state = state,
            loadProfile = viewModel::loadProfile,
            loadGroups = viewModel::deviceGroups,
            loadChart = { viewModel.deviceChart(it) },
            loadReservation = HotspotManager::dhcpReservation,
            setReservation = HotspotManager::setDhcpReservation,
            onSave = { nickname, tags, group -> viewModel.saveDeviceProfile(mac, nickname, tags, group) },
            onForget = { viewModel.forgetDevice(mac) },
            onCopy = copy,
            onDismiss = { openDevice = null },
        )
    }

    quotaSim?.let { subId ->
        val sim = state.sims.firstOrNull { it.subId == subId }
        if (sim == null) {
            quotaSim = null
        } else {
            SimQuotaSheet(
                sim = sim,
                onSave = { enabled, limit, period, day -> viewModel.saveSimQuota(subId, enabled, limit, period, day) },
                onDismiss = { quotaSim = null },
            )
        }
    }

    usageSim?.let { subId ->
        val sim = state.sims.firstOrNull { it.subId == subId }
        if (sim == null) {
            usageSim = null
        } else {
            SimUsageSheet(
                sim = sim,
                onSave = { bytes -> viewModel.setSimUsage(subId, bytes) },
                onDismiss = { usageSim = null },
            )
        }
    }

    when (confirm) {
        HotspotConfirm.Disable -> HgConfirmDialog(
            title = "关闭热点？",
            message = buildString {
                val count = state.clients.size
                append(if (count > 0) "连着的 $count 台设备会断开，" else "")
                append("后台也会打不开。要重新开，得回到这台手机上操作。")
            },
            confirmText = "关闭热点",
            destructive = true,
            icon = LucideIcons.Power,
            onConfirm = {
                confirm = null
                viewModel.disableHotspot()
            },
            onDismiss = { confirm = null },
        )

        HotspotConfirm.Restart -> HgConfirmDialog(
            title = "重启热点？",
            message = "热点会关掉再开，设备断开十来秒后自动重连。配置不变。",
            confirmText = "重启",
            icon = LucideIcons.RotateCw,
            onConfirm = {
                confirm = null
                viewModel.restartHotspot()
            },
            onDismiss = { confirm = null },
        )

        null -> Unit
    }
}
