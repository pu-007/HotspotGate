package com.hotspotgate.app.sim

/** 网络制式。只区分用户真正关心的几档。 */
enum class NetworkGeneration(val label: String) {
    NR("5G"),
    LTE("4G"),
    WCDMA("3G"),
    GSM("2G"),
    UNKNOWN("—");

    companion object {
        /**
         * 把系统的网络类型名映射成用户看得懂的代际。
         *
         * 系统给的名字五花八门（NR / LTE_CA / HSPAP / TD_SCDMA …），
         * 这里只关心「几 G」，细分制式对用户没意义。
         */
        fun fromSystemName(raw: String?): NetworkGeneration = when {
            raw == null -> UNKNOWN
            raw.contains("NR", ignoreCase = true) -> NR
            raw.contains("LTE", ignoreCase = true) -> LTE
            raw.contains("HSPA", ignoreCase = true) ||
                raw.contains("UMTS", ignoreCase = true) ||
                raw.contains("WCDMA", ignoreCase = true) ||
                raw.contains("SCDMA", ignoreCase = true) ||
                raw.contains("EVDO", ignoreCase = true) -> WCDMA
            raw.contains("GSM", ignoreCase = true) ||
                raw.contains("GPRS", ignoreCase = true) ||
                raw.contains("EDGE", ignoreCase = true) -> GSM
            else -> UNKNOWN
        }
    }
}

/**
 * 信号格数的统一口径。
 *
 * 系统给的 level 不能直接用——它按 carrier config 里的阈值算，而那些阈值各家各调，
 * 同一台机器上不同制式甚至不是一把尺子。测试机（LineageOS / alioth）实测：
 *
 * ```
 * LTE  lte_rsrp_thresholds_int_array      = -128 -118 -108 -98
 * 5G   5g_nr_ssrsrp_thresholds_int_array  = -110  -90  -80 -65
 * ```
 *
 * LTE 那套比 AOSP 默认（-115/-105/-95/-85）整整放宽了 13 dB，NR 却是标准值。
 * 结果就是同一个物理强度，走 4G 显示三格，走 5G 只剩一格——用户看到的
 * 「开了数据的卡信号突然变得非常差」就是这么来的。同位置实测下行 5 Mbps / 57 ms（5G SA）
 * 对 6.6 Mbps / 58 ms（4G），可用性几乎没差别，差的全在格数上。
 *
 * 所以这里自己按 dBm 分档。LTE 的 RSRP 和 NR 的 SS-RSRP 物理含义一致，
 * 都是参考信号接收功率，本来就该同尺同量；2G/3G 的 rssi、rscp 量级也接近，一并共用。
 */
object SignalScale {

    /** 每一格的下限，从「极好」往下排。 */
    private val THRESHOLDS = intArrayOf(-85, -95, -105, -115)

    /** dBm 读不到时返回 null，由调用方决定退回系统给的值。 */
    fun levelOf(dbm: Int?): Int? {
        if (dbm == null) return null
        THRESHOLDS.forEachIndexed { index, floor ->
            if (dbm >= floor) return 4 - index
        }
        return 0
    }
}

/** 用户可以为某张卡设定的优先网络。 */
enum class NetworkPreference(val label: String, val description: String) {
    PREFER_5G("5G 优先", "有 5G 信号就用 5G"),
    LTE_ONLY("仅 4G", "锁定 4G，更省电、信号更稳"),
    ;

    companion object {
        /** `NETWORK_TYPE_BITMASK_NR = 1 shl (NETWORK_TYPE_NR - 1)`，即第 19 位。 */
        const val NR_BIT = 1L shl 19

        /**
         * 从「允许的网络类型」掩码判断当前偏好。
         *
         * 判定依据只认这一个掩码，不认 `Settings.Global.preferred_network_mode`。
         * 后者在现代 Android 上已经是遗留物：系统真正下发给 radio 的是掩码，
         * 而那个 settings 项谁都能写、写了也不生效。曾经拿它当状态源，
         * 结果就是「界面显示 5G、实际锁在 4G」这种自相矛盾。
         *
         * 掩码读不到（0）时按 5G 优先算——那是出厂默认，
         * 猜错也只是让「恢复 5G」按钮多显示一次，不会误导用户以为自己被锁了 4G。
         */
        fun fromAllowedMask(mask: Long): NetworkPreference =
            if (mask == 0L || (mask and NR_BIT) != 0L) PREFER_5G else LTE_ONLY
    }
}

/**
 * 一张 SIM 卡的完整状态。
 */
data class SimCard(
    /** 订阅 ID，系统内部标识，也是各种命令的入参。 */
    val subId: Int,
    /** 物理卡槽序号，从 0 开始。 */
    val slotIndex: Int,
    /** 运营商名，例如「中国广电」。 */
    val carrierName: String,
    /** 卡的显示名，例如「CARD 1」。 */
    val displayName: String,

    /** 当前网络制式。 */
    val generation: NetworkGeneration = NetworkGeneration.UNKNOWN,
    /** 信号格数 0–4，直接用来画信号条。 */
    val signalLevel: Int = 0,
    /** 信号强度绝对值（dBm），5G 用 ssRsrp、4G 用 rsrp。null 表示读不到。 */
    val signalDbm: Int? = null,

    /** 是否是当前的默认数据卡。 */
    val isDefaultData: Boolean = false,
    /** 这张卡的移动数据开关是否打开。 */
    val dataEnabled: Boolean = true,
    /** 卡注册上网络了没有。 */
    val inService: Boolean = true,
    /** 用户为这张卡选的优先网络。 */
    val preference: NetworkPreference = NetworkPreference.PREFER_5G,
    /** 制式清单比出厂默认少了东西——这张卡少了几档回落，信号会明显吃亏。 */
    val radioDegraded: Boolean = false,
    /** 当前开着哪些制式，例如「2G/3G/4G/5G」。 */
    val radioSummary: String = "",

    /** 本周期已用流量（这张卡的全部移动数据，含手机自用）。 */
    val consumedBytes: Long = 0L,
    /** 配额上限，0 表示未设置。 */
    val limitBytes: Long = 0L,
    val quotaEnabled: Boolean = false,
    /** 是否已因超限被断网。 */
    val breached: Boolean = false,
    val periodStartAt: Long = 0L,
    val periodEndAt: Long = 0L,
    /** 计费周期怎么算，以及按月时的账单日。设置上限的时候要回显。 */
    val period: com.hotspotgate.app.data.QuotaPeriod = com.hotspotgate.app.data.QuotaPeriod.MONTHLY,
    val resetDay: Int = 1,
) {
    val remainingBytes: Long get() = (limitBytes - consumedBytes).coerceAtLeast(0)

    val usedRatio: Float
        get() = if (limitBytes <= 0) 0f else (consumedBytes.toFloat() / limitBytes).coerceIn(0f, 1f)

    /**
     * 驻在 5G 上，而且是**真的**弱——按统一口径也只剩一格。
     *
     * 格数已经不受制式口径影响了（见 [SignalScale]），所以这里为真时是物理覆盖的问题：
     * 5G 基站密度远不如 4G，边缘位置常有「显示 5G、实际贴边」。这种时候锁 4G 往往更稳，
     * 但那是用户的取舍，界面只负责把情况说清楚。
     */
    val weakOn5g: Boolean
        get() = generation == NetworkGeneration.NR &&
            preference == NetworkPreference.PREFER_5G &&
            signalLevel <= 1

    /** 信号强度的文字描述，给读不懂 dBm 的人看。 */
    val signalLabel: String
        get() = when (signalLevel) {
            4 -> "极好"
            3 -> "较好"
            2 -> "一般"
            1 -> "较弱"
            else -> "无信号"
        }
}
