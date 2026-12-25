package com.hotspotgate.app.sim

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell

/**
 * 设备出厂时给每个卡槽定的制式清单。
 *
 * 为什么需要它：切 5G / 4G 时要下发一份「允许的网络类型」掩码，而这份掩码里除了 NR 那一位，
 * 其余部分应该原样保留设备本来支持的制式。以前是拿**当前掩码**当基准做增删——只要当前值
 * 本身是坏的，坏就会被一路固化下去，而且越改越坏。
 *
 * 这不是假想：测试机上联通卡的掩码是 `CDMA|EVDO|1xRTT|EVDO_B|EHRPD|LTE|NR`，
 * 一位 GSM/WCDMA 都没有。联通是 GSM/WCDMA 系的运营商，这等于把它的 2G/3G 回落整个砍掉，
 * 只剩 LTE 和 NR 两根独苗。在这个基准上再点一下「锁定 4G」，就只剩 LTE 一根了。
 * 同机的广电卡则是正常的 `GSM|WCDMA|LTE|NR`——正好等于出厂默认。
 *
 * 所以基准要取出厂默认：`ro.telephony.default_network` 按卡槽给出每个槽的网络模式号，
 * 再按 AOSP `RadioAccessFamily` 的口径展开成掩码。这样切换制式顺带就把被弄脏的卡修回来了。
 */
object RadioProfile {

    // 掩码里每一位的定义是 `1 shl (NETWORK_TYPE_X - 1)`，跟 TelephonyManager 的
    // NETWORK_TYPE_BITMASK_* 一一对应。
    private const val GPRS = 1L shl 0
    private const val EDGE = 1L shl 1
    private const val UMTS = 1L shl 2
    private const val CDMA_IS95 = 1L shl 3
    private const val EVDO_0 = 1L shl 4
    private const val EVDO_A = 1L shl 5
    private const val RTT_1X = 1L shl 6
    private const val HSDPA = 1L shl 7
    private const val HSUPA = 1L shl 8
    private const val HSPA = 1L shl 9
    private const val EVDO_B = 1L shl 11
    private const val LTE_BIT = 1L shl 12
    private const val EHRPD = 1L shl 13
    private const val HSPAP = 1L shl 14
    private const val GSM_BIT = 1L shl 15
    private const val TDSCDMA_BIT = 1L shl 16

    // AOSP RadioAccessFamily 里的分组，网络模式号就是按这几组拼出来的
    private const val GSM = GSM_BIT or GPRS or EDGE
    private const val WCDMA = UMTS or HSDPA or HSUPA or HSPA or HSPAP
    private const val CDMA = CDMA_IS95 or RTT_1X
    private const val EVDO = EVDO_0 or EVDO_A or EVDO_B or EHRPD
    private const val LTE = LTE_BIT
    private const val TDSCDMA = TDSCDMA_BIT
    private const val NR = NetworkPreference.NR_BIT

    /**
     * 网络模式号 → 掩码，对应 `RILConstants.NETWORK_MODE_*`。
     *
     * 只列到 33，那是目前 AOSP 定义到的最后一个。遇到表外的值就当读不到，
     * 宁可退回老办法，也不要凭空造一份可能把制式改没的清单。
     */
    private val MODE_TO_MASK: Map<Int, Long> = mapOf(
        0 to (GSM or WCDMA),
        1 to GSM,
        2 to WCDMA,
        3 to (GSM or WCDMA),
        4 to (CDMA or EVDO),
        5 to CDMA,
        6 to EVDO,
        7 to (GSM or WCDMA or CDMA or EVDO),
        8 to (LTE or CDMA or EVDO),
        9 to (LTE or GSM or WCDMA),
        10 to (LTE or CDMA or EVDO or GSM or WCDMA),
        11 to LTE,
        12 to (LTE or WCDMA),
        13 to TDSCDMA,
        14 to (TDSCDMA or WCDMA),
        15 to (LTE or TDSCDMA),
        16 to (TDSCDMA or GSM),
        17 to (LTE or TDSCDMA or GSM),
        18 to (TDSCDMA or GSM or WCDMA),
        19 to (LTE or TDSCDMA or WCDMA),
        20 to (LTE or TDSCDMA or GSM or WCDMA),
        21 to (TDSCDMA or CDMA or EVDO or GSM or WCDMA),
        22 to (LTE or TDSCDMA or CDMA or EVDO or GSM or WCDMA),
        23 to NR,
        24 to (NR or LTE),
        25 to (NR or LTE or CDMA or EVDO),
        26 to (NR or LTE or GSM or WCDMA),
        27 to (NR or LTE or CDMA or EVDO or GSM or WCDMA),
        28 to (NR or LTE or WCDMA),
        29 to (NR or LTE or TDSCDMA),
        30 to (NR or LTE or TDSCDMA or GSM),
        31 to (NR or LTE or TDSCDMA or WCDMA),
        32 to (NR or LTE or TDSCDMA or GSM or WCDMA),
        33 to (NR or LTE or TDSCDMA or CDMA or EVDO or GSM or WCDMA),
    )

    /** `ro.telephony.default_network` 是只读属性，一个进程周期内读一次就够。 */
    @Volatile
    private var cachedModes: List<Int>? = null

    /**
     * 某个卡槽的出厂默认掩码。读不到就返回 null，由调用方决定怎么退。
     *
     * 属性形如 `26,26`，按卡槽逗号分隔；单卡机器只有一个值，那就所有槽共用它。
     */
    suspend fun factoryMask(slotIndex: Int): Long? {
        val modes = cachedModes ?: readModes().also { cachedModes = it }
        if (modes.isEmpty()) return null

        val mode = modes.getOrNull(slotIndex) ?: modes.first()
        return MODE_TO_MASK[mode].also {
            if (it == null) Logx.w("卡槽 $slotIndex 的出厂网络模式 $mode 不在已知表里")
        }
    }

    private suspend fun readModes(): List<Int> {
        val result = RootShell.slow.exec("getprop ro.telephony.default_network 2>/dev/null")
        val raw = result.firstLine().orEmpty()
        val modes = raw.split(',').mapNotNull { it.trim().toIntOrNull() }
        if (modes.isEmpty()) {
            Logx.w("读不到 ro.telephony.default_network（原值「$raw」），制式基准只能退回当前值")
        } else {
            Logx.d("出厂网络模式：${modes.joinToString()}")
        }
        return modes
    }

    /**
     * 这张卡的制式清单是不是比出厂默认少了东西。
     *
     * 只比 NR 以外的位——NR 那一位本来就归用户的「5G 优先 / 仅 4G」管，
     * 用户主动锁 4G 不该被说成「配置异常」。
     */
    fun isDegraded(currentMask: Long, factoryMask: Long?): Boolean {
        // chopin 常用手动 LTE/NR 掩码，不能自动重置到全制式。
        if (android.os.Build.DEVICE == "chopin" || factoryMask == null || currentMask == 0L) return false
        val expected = factoryMask and NR.inv()
        val actual = currentMask and NR.inv()
        // 只关心「缺」，多出来的位是 ROM 自己加的，不算毛病
        return (expected and actual.inv()) != 0L
    }

    /** 把掩码里开着的制式列成人话，用于日志和界面提示。 */
    fun describe(mask: Long): String {
        val parts = buildList {
            if (mask and GSM != 0L) add("2G")
            if (mask and WCDMA != 0L) add("3G")
            if (mask and TDSCDMA != 0L) add("TD-SCDMA")
            if (mask and (CDMA or EVDO) != 0L) add("CDMA")
            if (mask and LTE != 0L) add("4G")
            if (mask and NR != 0L) add("5G")
        }
        return if (parts.isEmpty()) "无" else parts.joinToString("/")
    }
}
