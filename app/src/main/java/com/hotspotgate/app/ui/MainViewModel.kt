package com.hotspotgate.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.hotspot.HotspotActionResult
import com.hotspotgate.app.hotspot.HotspotManager
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimActionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 一次性提示（Snackbar 之类）。 */
data class UiMessage(val text: String, val isError: Boolean, val id: Long)

/** SIM 卡上那几个会真正改变联网状态的操作。 */
enum class SimAction { Data, Preference, DefaultData, Restore, RepairRadio }

/**
 * 一个正在执行的 SIM 操作。
 *
 * 这些操作都要绕到 root 侧去调 telephony binder，再等系统把状态落定，
 * 慢的时候好几秒。没有 loading 的话按钮点下去毫无反应，看着就像卡死了。
 */
data class SimBusy(val subId: Int, val action: SimAction)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val state: StateFlow<GateState> = HotspotManager.state

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    /** 设置页里正在编辑、尚未保存的草稿。null 表示还没开始编辑。 */
    private val _draft = MutableStateFlow<HotspotConfig?>(null)
    val draft: StateFlow<HotspotConfig?> = _draft.asStateFlow()

    /** 正在执行的 SIM 操作，界面据此给对应按钮转圈。 */
    private val _busySims = MutableStateFlow<Set<SimBusy>>(emptySet())
    val busySims: StateFlow<Set<SimBusy>> = _busySims.asStateFlow()

    init {
        viewModelScope.launch {
            _draft.value = HotspotManager.currentConfig()
        }
    }

    fun enableHotspot() {
        viewModelScope.launch {
            when (val result = HotspotManager.enableHotspot()) {
                is HotspotActionResult.Success -> post("热点已开启", isError = false)
                is HotspotActionResult.Failure -> post(result.reason, isError = true)
            }
        }
    }

    /** 调用方必须已经弹过确认框（需求 F-14）。 */
    fun disableHotspot() {
        viewModelScope.launch {
            when (val result = HotspotManager.disableHotspot()) {
                is HotspotActionResult.Success -> post("热点已关闭", isError = false)
                is HotspotActionResult.Failure -> post(result.reason, isError = true)
            }
        }
    }

    fun retryRoot() {
        viewModelScope.launch {
            val available = HotspotManager.refreshRootState()
            post(
                if (available) "已获得 root 权限" else "仍然无法获得 root，请检查 Magisk 授权",
                isError = !available,
            )
        }
    }

    fun updateDraft(transform: (HotspotConfig) -> HotspotConfig) {
        _draft.value = _draft.value?.let(transform)
    }

    /** 丢弃草稿，回到已保存的配置。 */
    fun resetDraft() {
        viewModelScope.launch { _draft.value = HotspotManager.currentConfig() }
    }

    fun saveDraft(restartHotspot: Boolean) {
        val config = _draft.value ?: return
        viewModelScope.launch {
            when (val result = HotspotManager.saveConfig(config, restartHotspot)) {
                is HotspotActionResult.Success ->
                    post(if (restartHotspot) "已保存并重启热点" else "设置已保存", isError = false)

                is HotspotActionResult.Failure -> post(result.reason, isError = true)
            }
            _draft.value = HotspotManager.currentConfig()
        }
    }

    /** 保存设备的昵称、标签和分组。三项一起提交，界面上就是一次「保存」。 */
    fun saveDeviceProfile(mac: String, nickname: String?, tags: List<String>, group: String?) {
        viewModelScope.launch {
            runCatching {
                HotspotManager.renameDevice(mac, nickname)
                HotspotManager.setDeviceTags(mac, tags)
                HotspotManager.setDeviceGroup(mac, group)
            }.onSuccess { post("已保存设备信息", isError = false) }
                .onFailure { post("保存失败：${it.message}", isError = true) }
        }
    }

    /**
     * 保存 Web 后台的登录凭据。
     *
     * [password] 传 null 表示不动密码——只改用户名或开关一下时不必重输。
     */
    fun saveWebAuth(enabled: Boolean, username: String, password: String?) {
        viewModelScope.launch {
            when (val result = HotspotManager.updateWebAuth(enabled, username, password)) {
                is HotspotActionResult.Success ->
                    post(if (enabled) "已开启后台登录" else "已关闭后台登录", isError = false)

                is HotspotActionResult.Failure -> post(result.reason, isError = true)
            }
        }
    }

    /** 手动重置流量配额并恢复移动数据。 */
    fun resetQuota() {
        viewModelScope.launch {
            runCatching { HotspotManager.resetQuota() }
                .onSuccess { post("流量配额已重置", isError = false) }
                .onFailure { post("重置失败：${it.message}", isError = true) }
        }
    }

    /** 熔断后临时恢复移动数据（不清零用量）。 */
    fun restoreMobileData() {
        viewModelScope.launch {
            runCatching { HotspotManager.restoreMobileData() }
                .onSuccess { post("已恢复移动数据", isError = false) }
                .onFailure { post("恢复失败：${it.message}", isError = true) }
        }
    }

    // —— SIM 卡管控。每个操作都会真实改变联网状态，所以结果一律给用户回执 ——

    fun toggleSimData(subId: Int, enabled: Boolean) = runSimAction(
        subId = subId,
        action = SimAction.Data,
        success = if (enabled) "已开启该卡数据" else "已断开该卡数据",
    ) { HotspotManager.setSimDataEnabled(subId, enabled) }

    fun toggleSimPreference(subId: Int, slotIndex: Int, preference: NetworkPreference) =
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
                .onSuccess {
                    post(if (bytes == 0L) "已清零该卡用量" else "用量已更新", isError = false)
                }
                .onFailure { post("保存失败：${it.message}", isError = true) }
        }
    }

    fun saveSimQuota(
        subId: Int,
        enabled: Boolean,
        limitBytes: Long,
        period: com.hotspotgate.app.data.QuotaPeriod,
        resetDay: Int,
    ) {
        viewModelScope.launch {
            runCatching {
                HotspotManager.updateSimQuota(subId, enabled, limitBytes, period, resetDay)
            }
                .onSuccess { post("流量上限已保存", isError = false) }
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

    fun clearError() = HotspotManager.clearError()

    fun consumeMessage() {
        _message.value = null
    }

    private fun post(text: String, isError: Boolean) {
        _message.value = UiMessage(text, isError, System.currentTimeMillis())
    }
}
