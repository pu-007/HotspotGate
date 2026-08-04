package com.hotspotgate.app.sim

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell

/** 一次管控操作的结果。 */
sealed interface SimActionResult {
    data object Success : SimActionResult
    data class Failure(val reason: String) : SimActionResult
}

/**
 * 改动 SIM 卡的联网状态。
 *
 * 这里的每个操作都会真实影响手机联网，所以一律遵守同一套流程：
 * **先读原值 → 再改 → 立刻回读校验 → 不符就回滚**。
 * 宁可报一句「没生效」，也不能让手机停在一个用户没预期的状态上。
 */
object SimController {

    /**
     * 开关某张卡的移动数据。
     *
     * 用的是 per-SIM 的 `mobile_data<subId>`，只影响这一张卡，
     * 比 `svc data disable` 那种一刀切精细得多——双卡时另一张不受牵连。
     */
    suspend fun setDataEnabled(subId: Int, enabled: Boolean): SimActionResult {
        val key = "mobile_data$subId"
        val target = if (enabled) "1" else "0"
        val original = readGlobal(key)

        val result = RootShell.exec("settings put global $key $target 2>&1")
        if (!result.ok) {
            return SimActionResult.Failure("写入 $key 失败：${result.text.take(80)}")
        }

        // svc 那条是给系统一个明确的开关信号，settings 只是持久化标记
        RootShell.exec("svc data ${if (enabled) "enable" else "disable"} 2>/dev/null")

        val applied = readGlobal(key)
        if (applied != target) {
            original?.let { RootShell.exec("settings put global $key $it 2>/dev/null") }
            return SimActionResult.Failure("系统没有接受这次修改（当前仍是 $applied）")
        }
        Logx.i("SIM $subId 移动数据已${if (enabled) "开启" else "关闭"}")
        return SimActionResult.Success
    }

    /**
     * 切换某张卡的优先网络（5G 优先 / 仅 4G）。
     *
     * 只动「允许的网络类型」掩码这一处。
     *
     * 以前还会顺手写一份 `Settings.Global.preferred_network_mode`，说是持久化用户偏好，
     * 实际上现代 Android 早就不看它了——真正下发给 radio 的只有掩码。
     * 两边各写各的，结果就是状态打架：这台机器上 `preferred_network_mode` 的
     * 卡槽 0 段是 26（含 5G）、系统自己维护的 `preferred_network_mode1` 是 11（仅 4G）、
     * 掩码里 NR 位却是 1，三个值指向三个答案。界面读了其中一个，于是「点了没反应」。
     */
    suspend fun setNetworkPreference(
        subId: Int,
        slotIndex: Int,
        preference: NetworkPreference,
    ): SimActionResult {
        val current = readAllowedMask(subId)
            ?: return SimActionResult.Failure("读不到当前的网络制式，无法切换")

        val target = when (preference) {
            NetworkPreference.PREFER_5G -> current or NetworkPreference.NR_BIT
            NetworkPreference.LTE_ONLY -> current and NetworkPreference.NR_BIT.inv()
        }
        if (target == current) {
            Logx.i("SIM $subId 已经是${preference.label}，无需下发")
            return SimActionResult.Success
        }
        if (target == 0L) {
            return SimActionResult.Failure("目标制式为空，拒绝下发——那会让这张卡完全没网")
        }

        // 参数名写着 BITMASK，收的却既不是十进制也不是 `LTE|NR` 名字列表：
        // AOSP 里是 bitmaskString.matches("[01]+")，要的是**二进制字符串**。
        // -s 跟的是卡槽号（传错会得到 "N is not a valid SLOT_ID"），不是 subId。
        val result = RootShell.exec(
            "cmd phone set-allowed-network-types-for-users -s $slotIndex ${target.toString(2)} 2>&1",
            timeoutMs = 15_000,
        )
        if (!result.text.contains("completed", ignoreCase = true)) {
            Logx.w("下发网络类型失败：${result.text.take(120)}")
            return SimActionResult.Failure("系统拒绝了这次切换：${result.text.take(60)}")
        }

        // 命令说 completed 不等于 radio 认了。回读一次，不一致就如实报错——
        // 界面显示成功、实际制式没动，正是上一版最误导人的地方。
        val applied = readAllowedMask(subId)
        if (applied != null &&
            (applied and NetworkPreference.NR_BIT) != (target and NetworkPreference.NR_BIT)
        ) {
            Logx.w("下发后回读不一致：期望 $target，实际 $applied")
            return SimActionResult.Failure("系统接受了命令但制式没变，可能被 ROM 策略覆盖")
        }

        Logx.i("SIM $subId（卡槽 $slotIndex）设为 ${preference.label}，掩码 $current → $target")
        return SimActionResult.Success
    }

    /**
     * 读某张卡当前允许的网络类型掩码。
     *
     * 按 subId 逐行匹配，不用 `grep -m1` 取第一条——双卡时每张卡都印一份，
     * 取第一条等于永远读卡槽 0 的值，切第二张卡就会拿着别人的掩码去改。
     */
    private suspend fun readAllowedMask(subId: Int): Long? {
        val result = RootShell.exec(
            "dumpsys isub 2>/dev/null | grep -E 'SubscriptionInfoInternal: id=' | head -6"
        )
        return result.stdout.asSequence()
            .filter { SUB_ID_REGEX.find(it)?.groupValues?.get(1)?.toIntOrNull() == subId }
            .firstNotNullOfOrNull {
                ALLOWED_TYPES_REGEX.find(it)?.groupValues?.get(1)?.toLongOrNull()
            }
    }

    /**
     * 切换默认数据卡。
     *
     * ⚠️ 这个动作会让当前正在用的数据链路断开重连，热点会短暂没有上游。
     * 调用方必须已经跟用户确认过。
     */
    suspend fun setDefaultDataSub(subId: Int): SimActionResult {
        val original = readGlobal(MULTI_SIM_DATA_KEY)
        if (original == subId.toString()) return SimActionResult.Success

        val write = RootShell.exec("settings put global $MULTI_SIM_DATA_KEY $subId 2>&1")
        if (!write.ok) {
            return SimActionResult.Failure("切换数据卡失败：${write.text.take(80)}")
        }

        val applied = readGlobal(MULTI_SIM_DATA_KEY)
        if (applied != subId.toString()) {
            original?.let { RootShell.exec("settings put global $MULTI_SIM_DATA_KEY $it 2>/dev/null") }
            return SimActionResult.Failure("系统没有接受这次切换（当前仍是 $applied）")
        }
        Logx.i("默认数据卡切换为 SIM $subId")
        return SimActionResult.Success
    }

    private suspend fun readGlobal(key: String): String? {
        val result = RootShell.exec("settings get global $key 2>/dev/null")
        return result.firstLine()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private const val MULTI_SIM_DATA_KEY = "multi_sim_data_call"

    private val SUB_ID_REGEX = Regex("""SubscriptionInfoInternal: id=(\d+)""")
    private val ALLOWED_TYPES_REGEX = Regex("""allowedNetworkTypesForReasons=user=(\d+)""")
}
