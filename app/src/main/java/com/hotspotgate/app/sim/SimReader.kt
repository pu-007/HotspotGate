package com.hotspotgate.app.sim

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell

/**
 * 运营商名的中文写法。
 *
 * 系统给的名字看卡和固件心情：同一张联通卡，有的机器报「中国联通」，有的报「China Unicom」，
 * 还有「CHN-UNICOM」。界面上统一成用户最熟悉的那个。
 */
object CarrierNames {
    private val ALIASES = listOf(
        "中国移动" to listOf("china mobile", "chn-cmcc", "cmcc", "中国移动"),
        "中国联通" to listOf("china unicom", "chn-unicom", "cucc", "unicom", "中国联通"),
        "中国电信" to listOf("china telecom", "chn-ct", "ctcc", "中国电信"),
        "中国广电" to listOf("china broadnet", "cbn", "中国广电", "broadnet"),
    )

    fun localize(raw: String): String {
        val key = raw.trim().lowercase()
        if (key.isEmpty()) return raw
        return ALIASES.firstOrNull { (_, names) -> names.any { key == it || key.contains(it) } }?.first ?: raw.trim()
    }

    /**
     * 按运营商代码认人。没信号的时候系统给的运营商名会变成「没有服务」，
     * 但卡里的 MCC/MNC 不会变——460-15 永远是广电。
     */
    fun fromMccMnc(mcc: String?, mnc: String?): String? {
        if (mcc != "460" || mnc.isNullOrBlank()) return null
        return when (mnc.padStart(2, '0')) {
            "00", "02", "04", "07", "08", "13", "20" -> "中国移动"
            "01", "06", "09", "10" -> "中国联通"
            "03", "05", "11", "12" -> "中国电信"
            "15" -> "中国广电"
            else -> null
        }
    }

    /** 系统在没服务时塞进运营商名的那些说法。 */
    fun isNoService(raw: String): Boolean {
        val key = raw.trim().lowercase()
        return NO_SERVICE.any { key.contains(it) }
    }

    private val NO_SERVICE = listOf("没有服务", "无服务", "no service", "emergency", "紧急", "searching", "正在搜索")
}

/** 从系统读出来的一张卡的原始信息（不含流量与配额）。 */
data class SimSnapshot(
    val subId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val displayName: String,
    val generation: NetworkGeneration,
    val signalLevel: Int,
    val signalDbm: Int?,
    val isDefaultData: Boolean,
    val dataEnabled: Boolean,
    /** 卡注册上网络了没有。没注册上的卡信号、制式都没有意义。 */
    val inService: Boolean,
    val preference: NetworkPreference,
    /**
     * 当前允许的网络类型掩码。
     * 下发时以出厂默认为基准只改 NR 一位——见 [RadioProfile]。
     */
    val allowedMask: Long,
    /** 制式清单比出厂默认少了东西，这张卡的信号会明显吃亏。 */
    val radioDegraded: Boolean,
    /** 当前开着哪些制式，例如「2G/3G/4G/5G」。 */
    val radioSummary: String,
)

/**
 * 读取 SIM 卡状态。
 *
 * 全部走 root + dumpsys/settings，不用 TelephonyManager 的 Java API：
 * 后者读订阅列表要 READ_PHONE_STATE，读 IMSI 在 Android 10+ 更是直接被禁，
 * 而 dumpsys 一次就能把多张卡的信息连同信号、制式一起拿全。
 *
 * 为了少开几次 su，所有查询合成一条命令，用 `@@` 标记分段。
 */
object SimReader {

    private const val SECTION_SUB = "@@SUB"
    private const val SECTION_REGISTRY = "@@REG"
    private const val SECTION_SETTINGS = "@@SET"

    /** MIUI 和 AOSP 的订阅信息字段顺序、末尾字段并不完全一致。 */
    private val SUB_ID_REGEX = Regex("""(?:^|[\s,{])id=(\d+)""")
    private val SLOT_REGEX = Regex("""(?:^|[\s,{])simSlotIndex=(-?\d+)""")
    private val DISPLAY_NAME_REGEX = Regex("""(?:^|[\s,{])displayName=(.*?)(?=[,\s]+\w+=|[}]|$)""")
    private val CARRIER_NAME_REGEX = Regex("""(?:^|[\s,{])carrierName=(.*?)(?=[,\s]+\w+=|[}]|$)""")
    private val DEFAULT_DATA_REGEX = Regex("""defaultDataSubId=(-?\d+)""")
    private val PHONE_ID_REGEX = Regex("""Phone Id=(\d+)""")
    private val PRIMARY_REGEX = Regex("""primary=CellSignalStrength(\w+)""")
    private val DISPLAY_INFO_REGEX = Regex("""network=([A-Z_]+)""")
    private val MOBILE_DATA_REGEX = Regex("""^mobile_data(\d*)=(\d+)""")

    /**
     * 真正决定制式的那个掩码，就印在 SubscriptionInfoInternal 同一行里。
     * 按行取而不是全局 grep 第一条——双卡时每张卡都有自己的一份。
     */
    private val ALLOWED_MASK_REGEX = Regex("""allowedNetworkTypesForReasons=user=(\d+)""")
    private val MCC_REGEX = Regex("""\bmcc=(\d{3})\b""")
    private val MNC_REGEX = Regex("""\bmnc=(\d{2,3})\b""")

    suspend fun read(): List<SimSnapshot> {
        val output = RootShell.slow.exec(buildCommand(), timeoutMs = 15_000)
        if (!output.ok) {
            error("读取 SIM 信息失败，退出码 ${output.code}")
        }

        val sections = splitSections(output.stdout)
        val records = sections[SECTION_SUB].orEmpty()
        val active = records.indexOfFirst { it.trim() == "ActiveSubInfoList:" }
        val lines = if (active < 0) records else records.drop(active + 1)
            .takeWhile { it.trimStart().startsWith("{id=") }
        val subs = parseSubscriptions(lines)
        if (subs.isEmpty()) {
            check(active >= 0) { "缺少活动订阅列表" }
            return emptyList()
        }

        val defaultDataSubId = sections[SECTION_SUB].orEmpty()
            .firstNotNullOfOrNull { DEFAULT_DATA_REGEX.find(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?: -1

        val radioBySlot = parseRadioState(sections[SECTION_REGISTRY].orEmpty())
        val settings = parseSettings(sections[SECTION_SETTINGS].orEmpty())

        Logx.d("读到 ${subs.size} 张 SIM：${subs.joinToString { "sub${it.subId}@slot${it.slotIndex}" }}")
        val masks = if (subs.any { it.allowedMask == 0L }) readUserMasks() else emptyMap()
        return subs.map { sub ->
            val mask = masks[sub.subId to sub.slotIndex] ?: sub.allowedMask
            val radio = radioBySlot[sub.slotIndex]
            val factoryMask = RadioProfile.factoryMask(sub.slotIndex)
            val inService = sub.carrierName.isNotBlank() && !CarrierNames.isNoService(sub.carrierName)
            SimSnapshot(
                subId = sub.subId,
                slotIndex = sub.slotIndex,
                // 有服务就用系统给的名字（换成统一的中文写法）；没服务时系统只会说「没有服务」，
                // 那就按卡里的运营商代码认，实在认不出才退回「SIM 1」
                carrierName = when {
                    inService -> CarrierNames.localize(sub.carrierName)
                    else -> CarrierNames.fromMccMnc(sub.mcc, sub.mnc) ?: "SIM ${sub.slotIndex + 1}"
                },
                displayName = sub.displayName.ifBlank { "SIM ${sub.slotIndex + 1}" },
                generation = radio?.generation ?: NetworkGeneration.UNKNOWN,
                // 自己按 dBm 分档，别照抄系统那套各制式不统一的阈值（见 SignalScale）；
                // 只有 dBm 读不到时才退回系统给的 level
                signalLevel = radio?.let { SignalScale.levelOf(it.dbm) ?: it.level } ?: 0,
                signalDbm = radio?.dbm,
                isDefaultData = sub.subId == defaultDataSubId,
                // 没有 mobile_data<subId> 这一项时按开启算：系统默认就是开的
                dataEnabled = settings.mobileData[sub.subId] ?: true,
                inService = inService,
                preference = NetworkPreference.fromAllowedMask(mask),
                allowedMask = mask,
                radioDegraded = RadioProfile.isDegraded(mask, factoryMask),
                radioSummary = if (mask == 0L) "制式未知" else RadioProfile.describe(mask),
            )
        }
    }

    // MIUI 14 的 isub 省略了用户制式。只取需要的三列，并核对卡槽，避免换卡时串卡。
    internal suspend fun readUserMasks(): Map<Pair<Int, Int>, Long> {
        val result = RootShell.slow.exec(
            "content query --uri content://telephony/siminfo --projection _id:sim_id:allowed_network_types_for_reasons"
        )
        val row = Regex("""_id=(\d+), sim_id=(\d+), allowed_network_types_for_reasons=.*?user=(\d+)""")
        return result.stdout.mapNotNull { line ->
            val match = row.find(line) ?: return@mapNotNull null
            val (id, slot, mask) = match.destructured
            (id.toInt() to slot.toInt()) to mask.toLong()
        }.toMap()
    }

    private fun buildCommand(): String = buildString {
        append("echo $SECTION_SUB; ")
        // 整行取出交给 Kotlin 解析。别在这里用 {n,m} 截断——Android 自带的 toybox grep
        // 不支持大范围重复计数，会直接报 invalid repetition count 然后整条命令失败。
        // 匹配的行只有几条，多传几 KB 无所谓。
        append("dumpsys isub 2>/dev/null | grep -E 'defaultDataSubId=|SubscriptionInfoInternal:|SubscriptionInfo:|ActiveSubInfoList|AllSubInfoList|^[[:space:]]*[{]id='; ")
        append("echo $SECTION_REGISTRY; ")
        append("dumpsys telephony.registry 2>/dev/null | grep -E 'Phone Id=|mSignalStrength=|mTelephonyDisplayInfo=' | head -40; ")
        append("echo $SECTION_SETTINGS; ")
        append("settings list global 2>/dev/null | grep -E '^mobile_data|^multi_sim_data_call' || true")
    }

    private fun splitSections(lines: List<String>): Map<String, List<String>> {
        val result = mutableMapOf<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("@@")) {
                current = mutableListOf()
                result[trimmed] = current
            } else {
                current?.add(line)
            }
        }
        return result
    }

    private data class ParsedSub(
        val subId: Int,
        val slotIndex: Int,
        val displayName: String,
        val carrierName: String,
        /** 允许的网络类型掩码，0 表示没读到。 */
        val allowedMask: Long,
        val mcc: String?,
        val mnc: String?,
    )

    private fun parseSubscriptions(lines: List<String>): List<ParsedSub> =
        lines.mapNotNull { line ->
            if (!line.contains("SubscriptionInfoInternal:") &&
                !line.contains("SubscriptionInfo:") &&
                !line.contains("{id=")
            ) {
                return@mapNotNull null
            }
            val subId = SUB_ID_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            val slotIndex = SLOT_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            ParsedSub(
                subId = subId,
                slotIndex = slotIndex,
                displayName = DISPLAY_NAME_REGEX.find(line)?.groupValues?.get(1)?.trim().orEmpty(),
                carrierName = CARRIER_NAME_REGEX.find(line)?.groupValues?.get(1)?.trim().orEmpty(),
                allowedMask = ALLOWED_MASK_REGEX.find(line)
                    ?.groupValues?.get(1)?.toLongOrNull() ?: 0L,
                mcc = MCC_REGEX.find(line)?.groupValues?.get(1),
                mnc = MNC_REGEX.find(line)?.groupValues?.get(1),
            )
        }
            // dumpsys 会把同一张卡打印多次，按 subId 去重
            .distinctBy { it.subId }
            .filter { it.slotIndex >= 0 }

    private data class RadioState(
        val generation: NetworkGeneration,
        val level: Int,
        val dbm: Int?,
    )

    /**
     * 解析每个卡槽的信号与制式。
     *
     * `dumpsys telephony.registry` 会按 `Phone Id=N` 分段，每段里各有一份
     * mSignalStrength 和 mTelephonyDisplayInfo。
     */
    private fun parseRadioState(lines: List<String>): Map<Int, RadioState> {
        val result = mutableMapOf<Int, RadioState>()
        var phoneId = -1
        var generation = NetworkGeneration.UNKNOWN
        var level = 0
        var dbm: Int? = null

        fun flush() {
            if (phoneId >= 0) {
                result.putIfAbsent(phoneId, RadioState(generation, level, dbm))
            }
        }

        for (line in lines) {
            PHONE_ID_REGEX.find(line)?.let {
                flush()
                phoneId = it.groupValues[1].toIntOrNull() ?: -1
                generation = NetworkGeneration.UNKNOWN
                level = 0
                dbm = null
                return@let
            }

            if (line.contains("mTelephonyDisplayInfo=")) {
                DISPLAY_INFO_REGEX.find(line)?.let {
                    generation = NetworkGeneration.fromSystemName(it.groupValues[1])
                }
            }

            if (line.contains("mSignalStrength=")) {
                // primary 字段直接点名当前主用的是哪个制式，不用自己猜
                val primary = PRIMARY_REGEX.find(line)?.groupValues?.get(1)
                val parsed = parseSignal(line, primary)
                level = parsed.first
                dbm = parsed.second
                if (generation == NetworkGeneration.UNKNOWN && primary != null) {
                    generation = NetworkGeneration.fromSystemName(primary)
                }
            }
        }
        flush()
        return result
    }

    /**
     * 从 SignalStrength 那一长串里挑出主用制式的 level 和 dBm。
     *
     * 注意 NR 段写成 `ssRsrp = -107`（等号两边有空格），其它段是 `rsrp=-107`，
     * 所以匹配时都要容忍空格。2147483647 是 Integer.MAX_VALUE，代表该项无效。
     */
    private fun parseSignal(line: String, primary: String?): Pair<Int, Int?> {
        val segment = when (primary?.lowercase()) {
            "nr" -> line.substringAfter("mNr=", "")
            "lte" -> line.substringAfter("mLte=", "").substringBefore(",mNr=")
            "wcdma" -> line.substringAfter("mWcdma=", "").substringBefore(",mTdscdma=")
            "tdscdma" -> line.substringAfter("mTdscdma=", "").substringBefore(",mLte=")
            "gsm" -> line.substringAfter("mGsm=", "").substringBefore(",mWcdma=")
            else -> ""
        }
        if (segment.isEmpty()) return 0 to null

        val level = Regex("""\bm?[Ll]evel\s*=\s*(\d+)""").find(segment)
            ?.groupValues?.get(1)?.toIntOrNull() ?: 0

        val dbmKey = when (primary?.lowercase()) {
            "nr" -> "ssRsrp"
            "lte" -> "rsrp"
            "wcdma", "tdscdma" -> "rscp"
            "gsm" -> "rssi"
            else -> null
        }
        val dbm = dbmKey?.let { key ->
            Regex("""\b$key\s*=\s*(-?\d+)""").find(segment)
                ?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it != Int.MAX_VALUE }
        }

        return level.coerceIn(0, 4) to dbm
    }

    private data class ParsedSettings(
        /** subId -> 数据是否开启。key 为 0 表示旧版的全局项。 */
        val mobileData: Map<Int, Boolean>,
    )

    private fun parseSettings(lines: List<String>): ParsedSettings {
        val mobileData = mutableMapOf<Int, Boolean>()

        for (raw in lines) {
            val line = raw.trim()
            MOBILE_DATA_REGEX.find(line)?.let { match ->
                val suffix = match.groupValues[1]
                val enabled = match.groupValues[2] == "1"
                // mobile_data 无后缀是旧的全局项，mobile_data1 才是 subId=1
                if (suffix.isNotEmpty()) {
                    suffix.toIntOrNull()?.let { mobileData[it] = enabled }
                }
            }
        }
        return ParsedSettings(mobileData)
    }
}
