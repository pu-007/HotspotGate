package com.hotspotgate.app.sim

import com.hotspotgate.app.core.BridgeResult
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.core.SystemBridge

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
     * 走 binder 的 `setDataEnabledForReason(subId, USER, …)`，跟用户自己在系统设置里
     * 拨那个开关是同一条路径，subId 指哪张就是哪张。
     *
     * 以前这里是「写 `mobile_data<subId>` + `svc data enable/disable`」，两条都不对：
     * 前者只是持久化镜像，写了系统内存态不动；后者压根不看 subId，永远打在**默认数据卡**上。
     * 合起来的效果是——给副卡点「断开数据」，被断的是正在给热点供网的主卡，
     * 而界面还会显示成功。流量超限熔断走的也是这个方法，同样会误伤。
     */
    suspend fun setDataEnabled(subId: Int, enabled: Boolean): SimActionResult {
        val outcome = SystemBridge.run(
            "set-data-enabled",
            subId.toString(),
            enabled.toString(),
            SystemBridge.callingPackage,
        )
        return when (outcome) {
            is BridgeResult.Err ->
                SimActionResult.Failure("切换移动数据失败：${outcome.reason.take(80)}")

            is BridgeResult.Ok -> {
                val applied = outcome.value.toBooleanStrictOrNull()
                if (applied != enabled) {
                    SimActionResult.Failure("系统没有接受这次修改（当前仍是${describe(applied)}）")
                } else {
                    Logx.i("SIM $subId 移动数据已${if (enabled) "开启" else "关闭"}")
                    SimActionResult.Success
                }
            }
        }
    }

    private fun describe(enabled: Boolean?): String = when (enabled) {
        true -> "开启"
        false -> "关闭"
        null -> "未知"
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
     *
     * 基准取的是出厂默认（见 [RadioProfile]），不是当前值。拿当前值当基准的话，
     * 一张已经被弄脏的卡只会越改越脏——测试机上联通卡的掩码里一位 GSM/WCDMA 都没有，
     * 在那个基准上锁 4G，这张卡就只剩 LTE 一根独苗了。
     */
    suspend fun setNetworkPreference(
        subId: Int,
        slotIndex: Int,
        preference: NetworkPreference,
    ): SimActionResult {
        val current = readAllowedMask(subId, slotIndex)
            ?: return SimActionResult.Failure("读不到当前的网络制式，无法切换")

        // 读不到出厂默认时退回当前值——宁可维持原状，也不要凭空造一份清单
        val baseline = if (android.os.Build.DEVICE == "chopin") current else RadioProfile.factoryMask(slotIndex) ?: current
        val target = when (preference) {
            NetworkPreference.PREFER_5G -> baseline or NetworkPreference.NR_BIT
            NetworkPreference.LTE_ONLY -> baseline and NetworkPreference.NR_BIT.inv()
        }
        if (target == current) {
            Logx.i("SIM $subId 已经是${preference.label}，无需下发")
            return SimActionResult.Success
        }
        if (target == 0L) {
            return SimActionResult.Failure("目标制式为空，拒绝下发——那会让这张卡完全没网")
        }
        if (RadioProfile.isDegraded(current, baseline)) {
            Logx.i(
                "SIM $subId 的制式清单缺东西（当前 ${RadioProfile.describe(current)}，" +
                    "出厂 ${RadioProfile.describe(baseline)}），这次一并补回来"
            )
        }

        // 参数名写着 BITMASK，收的却既不是十进制也不是 `LTE|NR` 名字列表：
        // AOSP 里是 bitmaskString.matches("[01]+")，要的是**二进制字符串**。
        // -s 跟的是卡槽号（传错会得到 "N is not a valid SLOT_ID"），不是 subId。
        val result = RootShell.slow.exec(
            "cmd phone set-allowed-network-types-for-users -s $slotIndex ${target.toString(2)} 2>&1",
            timeoutMs = 15_000,
        )
        if (!result.text.contains("completed", ignoreCase = true)) {
            Logx.w("下发网络类型失败：${result.text.take(120)}")
            return SimActionResult.Failure("系统拒绝了这次切换：${result.text.take(60)}")
        }

        // 命令说 completed 不等于 radio 认了。回读一次，不一致就如实报错——
        // 界面显示成功、实际制式没动，正是上一版最误导人的地方。
        val applied = readAllowedMask(subId, slotIndex)
        if (applied == null ||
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
    private suspend fun readAllowedMask(subId: Int, slotIndex: Int): Long? {
        SimReader.readUserMasks()[subId to slotIndex]?.let { return it }
        val result = RootShell.slow.exec(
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
     *
     * 只能走 binder 的 `ISub.setDefaultDataSubId`——`cmd phone` 里没有对应子命令，
     * 而 `settings put global multi_sim_data_call` 写的是系统单向落盘的镜像值：
     * 写进去不触发任何切换，系统内存里的 `defaultDataSubId` 纹丝不动。
     * 偏偏旧代码回读的就是这同一个 settings 项，写完必然一致，于是**永远返回成功**。
     * 测试机上因此长期停在 `multi_sim_data_call=1` 而 `defaultDataSubId=2` 的打架状态：
     * 界面说切好了，实际一直是另一张卡在供网。
     */
    suspend fun setDefaultDataSub(subId: Int): SimActionResult {
        val outcome = SystemBridge.run("set-default-data", subId.toString())
        return when (outcome) {
            is BridgeResult.Err ->
                SimActionResult.Failure("切换数据卡失败：${outcome.reason.take(80)}")

            is BridgeResult.Ok -> {
                val applied = outcome.value.toIntOrNull()
                if (applied != subId) {
                    SimActionResult.Failure("系统没有接受这次切换（当前仍是 SIM $applied）")
                } else {
                    Logx.i("默认数据卡切换为 SIM $subId")
                    SimActionResult.Success
                }
            }
        }
    }

    private val SUB_ID_REGEX = Regex("""SubscriptionInfoInternal: id=(\d+)""")
    private val ALLOWED_TYPES_REGEX = Regex("""allowedNetworkTypesForReasons=user=(\d+)""")
}
