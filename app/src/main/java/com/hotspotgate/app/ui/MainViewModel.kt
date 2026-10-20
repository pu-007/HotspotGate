package com.hotspotgate.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.hotspot.ChartRange
import com.hotspotgate.app.hotspot.ChartSeries
import com.hotspotgate.app.hotspot.HotspotActionResult
import com.hotspotgate.app.hotspot.HotspotManager
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimActionResult
import com.hotspotgate.app.ui.components.UiMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** SIM 卡上那几个会真正改变联网状态的操作。 */
enum class SimAction { Data, Preference, DefaultData, Restore, RepairRadio }

/**
 * 一个正在执行的 SIM 操作。
 *
 * 这些操作都要绕到 root 侧去调 telephony binder，再等系统把状态落定，
 * 慢的时候好几秒。没有 loading 的话按钮点下去毫无反应，看着就像卡死了。
 */
data class SimBusy(val subId: Int, val action: SimAction)

/** 概览页趋势图的状态。 */
data class ChartUiState(
    val range: ChartRange = ChartRange.DAY,
    val series: ChartSeries? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    val state: StateFlow<GateState> = HotspotManager.state

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    /** 正在执行的 SIM 操作，界面据此给对应按钮转圈。 */
    private val _busySims = MutableStateFlow<Set<SimBusy>>(emptySet())
    val busySims: StateFlow<Set<SimBusy>> = _busySims.asStateFlow()

    /** 正在保存的东西（热点配置、登录凭据……），按钮据此转圈。 */
    private val _saving = MutableStateFlow<Set<String>>(emptySet())
    val saving: StateFlow<Set<String>> = _saving.asStateFlow()

    private val chartRange = MutableStateFlow(ChartRange.DAY)

    /**
     * 趋势图：选中的范围一变就重新查，平时三十秒刷一次。
     *
     * 只在界面真的在看的时候查——WhileSubscribed 让 App 退到后台后这条链自己停下来。
     */
    val chart: StateFlow<ChartUiState> = chartRange
        .flatMapLatest { range ->
            flow {
                var last: ChartSeries? = null
                while (true) {
                    last = runCatching { HotspotManager.trafficChart(range) }.getOrNull() ?: last
                    emit(ChartUiState(range, last))
                    delay(CHART_REFRESH_MS)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChartUiState())

    /** 设备页「全部」那一栏：所有连过的设备，十五秒刷一次。 */
    val allDevices: StateFlow<List<DeviceProfile>> = flow {
        while (true) {
            runCatching { HotspotManager.allDevices() }.onSuccess { emit(it) }
            delay(DEVICES_REFRESH_MS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectChartRange(range: ChartRange) {
        chartRange.value = range
    }

    /** 一台设备的档案（昵称、标签、分组都在里面）。设备详情打开时读一次。 */
    suspend fun loadProfile(mac: String): DeviceProfile? =
        runCatching { HotspotManager.deviceProfiles()[mac] }.getOrNull()

    /** 已经用过的分组名，编辑分组时给出来点选。 */
    suspend fun deviceGroups(): List<String> = runCatching { HotspotManager.deviceGroups() }.getOrDefault(emptyList())

    /** 单台设备的流量曲线，设备详情里用。 */
    suspend fun deviceChart(mac: String, range: ChartRange = ChartRange.DAY): ChartSeries? =
        runCatching { HotspotManager.trafficChart(range, mac) }.getOrNull()

    // —— 热点 ——

    fun enableHotspot() = launchAction("hotspot", success = "热点已开启") { HotspotManager.enableHotspot() }

    /** 调用方必须已经弹过确认框（需求 F-14）。 */
    fun disableHotspot() = launchAction("hotspot", success = "热点已关闭") { HotspotManager.disableHotspot() }

    fun restartHotspot() = launchAction("hotspot", success = "热点已重启") { HotspotManager.restartHotspot() }

    fun retryRoot() {
        viewModelScope.launch {
            val available = HotspotManager.refreshRootState()
            post(
                if (available) "已获得 root 权限" else "还是拿不到 root，去 Magisk 里看看授权",
                isError = !available,
            )
        }
    }

    fun clearError() = HotspotManager.clearError()

    /**
     * 保存热点参数（SSID / 密码 / 加密 / 频段）。
     * [restart] 为 true 时立刻用新配置重开热点；否则只存下来，下次开热点时生效。
     */
    fun saveHotspot(config: HotspotConfig, restart: Boolean, onDone: () -> Unit = {}) =
        launchAction(
            key = "hotspot-config",
            success = if (restart) "已保存，热点已用新配置重启" else "已保存，下次开启热点时生效",
            onSuccess = onDone,
        ) { HotspotManager.saveConfig(config, restart) }

    /** 开关类设置，点了就生效。 */
    fun updateSettings(success: String? = null, transform: (HotspotConfig) -> HotspotConfig) {
        viewModelScope.launch {
            when (val result = HotspotManager.updateSettings(transform)) {
                is HotspotActionResult.Success -> success?.let { post(it, isError = false) }
                is HotspotActionResult.Failure -> post(result.reason, isError = true)
            }
        }
    }

    fun setLanDomain(enabled: Boolean?, domain: String?, onDone: () -> Unit = {}) =
        launchAction(
            key = "domain",
            success = when {
                domain != null -> "域名已改成 ${domain.trim().lowercase()}"
                enabled == true -> "固定域名已开启"
                else -> "固定域名已关闭"
            },
            onSuccess = onDone,
        ) { HotspotManager.setLanDomain(enabled, domain) }

    /**
     * 保存 Web 后台的登录凭据。
     *
     * [password] 传 null 表示不动密码——只改用户名或开关一下时不必重输。
     */
    fun saveWebAuth(enabled: Boolean, username: String, password: String?, onDone: () -> Unit = {}) =
        launchAction(
            key = "web-auth",
            success = if (enabled) "登录保护已开启，已登录的浏览器需要重新登录" else "登录保护已关闭",
            onSuccess = onDone,
        ) { HotspotManager.updateWebAuth(enabled, username, password) }

    // —— 设备 ——

    /** 保存设备的昵称、标签和分组。三项一起提交，界面上就是一次「保存」。 */
    fun saveDeviceProfile(mac: String, nickname: String?, tags: List<String>, group: String?) {
        viewModelScope.launch {
            runCatching {
                HotspotManager.renameDevice(mac, nickname)
                HotspotManager.setDeviceTags(mac, tags)
                HotspotManager.setDeviceGroup(mac, group)
            }.onSuccess { post("已保存", isError = false) }
                .onFailure { post("保存失败：${it.message}", isError = true) }
        }
    }

    fun forgetDevice(mac: String, onDone: () -> Unit = {}) =
        launchAction("forget-$mac", success = "已忘记这台设备", onSuccess = onDone) {
            HotspotManager.forgetDevice(mac)
        }

    // —— SIM 卡管控。每个操作都会真实改变联网状态，所以结果一律给用户回执 ——

    fun toggleSimData(subId: Int, enabled: Boolean) = runSimAction(
        subId = subId,
        action = SimAction.Data,
        success = if (enabled) "已打开这张卡的移动数据" else "已关闭这张卡的移动数据",
    ) { HotspotManager.setSimDataEnabled(subId, enabled) }

    fun setSimPreference(subId: Int, slotIndex: Int, preference: NetworkPreference) =
        runSimAction(subId, SimAction.Preference, "已切换为${preference.label}") {
            HotspotManager.setSimPreference(subId, slotIndex, preference)
        }

    /**
     * 把缺失的制式补回来。
     *
     * 下发的偏好跟现在一样，变的只是基准——重新按出厂默认算一遍掩码，
     * 被弄丢的 2G/3G 回落就回来了。
     */
    fun repairSimRadio(subId: Int, slotIndex: Int, preference: NetworkPreference) =
        runSimAction(subId, SimAction.RepairRadio, "已补回可用制式") {
            HotspotManager.setSimPreference(subId, slotIndex, preference)
        }

    fun setDefaultDataSim(subId: Int) =
        runSimAction(subId, SimAction.DefaultData, "已切换数据卡") {
            HotspotManager.setDefaultDataSim(subId)
        }

    fun restoreSimData(subId: Int) =
        runSimAction(subId, SimAction.Restore, "已恢复上网") {
            HotspotManager.restoreSimData(subId)
        }

    /** 校准已用量。传 0 就是清零——界面上走的是「填数字再保存」，本身即确认。 */
    fun setSimUsage(subId: Int, bytes: Long) {
        viewModelScope.launch {
            runCatching { HotspotManager.setSimUsage(subId, bytes) }
                .onSuccess { post(if (bytes == 0L) "已清零这张卡的用量" else "用量已校准", isError = false) }
                .onFailure { post("保存失败：${it.message}", isError = true) }
        }
    }

    fun saveSimQuota(subId: Int, enabled: Boolean, limitBytes: Long, period: QuotaPeriod, resetDay: Int) {
        viewModelScope.launch {
            runCatching { HotspotManager.updateSimQuota(subId, enabled, limitBytes, period, resetDay) }
                .onSuccess { post(if (enabled) "流量上限已保存" else "已关闭这张卡的流量上限", isError = false) }
                .onFailure { post("保存失败：${it.message}", isError = true) }
        }
    }

    private fun runSimAction(
        subId: Int,
        action: SimAction,
        success: String,
        block: suspend () -> SimActionResult,
    ) {
        viewModelScope.launch {
            val marker = SimBusy(subId, action)
            _busySims.update { it + marker }
            try {
                when (val result = runCatching { block() }.getOrElse {
                    SimActionResult.Failure(it.message ?: "操作失败")
                }) {
                    is SimActionResult.Success -> post(success, isError = false)
                    is SimActionResult.Failure -> post(result.reason, isError = true)
                }
            } finally {
                // 失败、取消都得把转圈停掉，否则按钮就永久禁用了
                _busySims.update { it - marker }
            }
        }
    }

    private fun launchAction(
        key: String,
        success: String,
        onSuccess: () -> Unit = {},
        block: suspend () -> HotspotActionResult,
    ) {
        viewModelScope.launch {
            _saving.update { it + key }
            try {
                when (val result = runCatching { block() }.getOrElse { HotspotActionResult.Failure(it.message ?: "操作失败") }) {
                    is HotspotActionResult.Success -> {
                        post(success, isError = false)
                        onSuccess()
                    }
                    is HotspotActionResult.Failure -> post(result.reason, isError = true)
                }
            } finally {
                _saving.update { it - key }
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun post(text: String, isError: Boolean) {
        _message.value = UiMessage(text, isError)
    }

    private companion object {
        const val CHART_REFRESH_MS = 30_000L
        const val DEVICES_REFRESH_MS = 15_000L
    }
}
