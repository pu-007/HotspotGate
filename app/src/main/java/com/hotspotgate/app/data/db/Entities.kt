package com.hotspotgate.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 设备类型。图标与展示名都由它决定。 */
enum class DeviceKind {
    IPHONE,
    IPAD,
    MAC,
    ANDROID,
    WINDOWS,
    LINUX,
    APPLE_OTHER,
    UNKNOWN;

    val displayName: String
        get() = when (this) {
            IPHONE -> "iPhone"
            IPAD -> "iPad"
            MAC -> "Mac"
            ANDROID -> "Android"
            WINDOWS -> "Windows"
            LINUX -> "Linux"
            APPLE_OTHER -> "Apple 设备"
            UNKNOWN -> "未知设备"
        }
}

/**
 * 设备档案。
 *
 * 主键用 MAC：iOS / Android 的随机 MAC 对同一个 SSID 是稳定的，
 * 断开重连还是同一个值，所以拿它做长期身份没问题。
 */
@Entity(tableName = "device_profiles")
data class DeviceProfile(
    @PrimaryKey val mac: String,

    /** 用户自己改的名字，优先级最高。 */
    val nickname: String? = null,
    /** 探测到的名字（mDNS 实例名或 DHCP hostname）。 */
    val detectedName: String? = null,
    /** 机型标识，例如 `iPhone14,5`、`MacBookAir10,1`。 */
    val modelIdentifier: String? = null,

    val kind: DeviceKind = DeviceKind.UNKNOWN,
    /** 0–100，用来决定新证据要不要覆盖旧判断。 */
    val kindConfidence: Int = 0,
    /** 判定依据，方便排查「为什么认成这个」。 */
    val kindEvidence: String? = null,

    /** 逗号分隔的标签。 */
    val tags: String = "",
    val groupName: String? = null,

    val lastIp: String? = null,
    val firstSeenAt: Long = 0L,
    val lastSeenAt: Long = 0L,

    /** 跨会话累计流量（客户端视角：rx=下载、tx=上传）。 */
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
) {
    /**
     * 界面上最终显示的名字。
     *
     * 探测到的名字这里再挡一道：早期版本可能把 iOS 的 UUID 服务实例名当设备名存了进来，
     * 与其写数据迁移，不如在展示时直接忽略掉这类机器串。
     */
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() }
            ?: detectedName?.takeIf { it.isNotBlank() && !it.looksMachineGenerated() }
            ?: "${kind.displayName} ${mac.replace(":", "").takeLast(4).uppercase()}"

    private fun String.looksMachineGenerated(): Boolean {
        if (UUID_PATTERN.matches(this)) return true
        return length >= 12 && all {
            it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == '-' || it == ':'
        }
    }

    val tagList: List<String>
        get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        val UUID_PATTERN =
            Regex("^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$")
    }
}

/** 采样粒度。粒度越粗保留越久。 */
enum class Granularity(val code: Int, val bucketMs: Long, val retentionMs: Long) {
    /** 原始采样，保留 1 小时。 */
    RAW(0, 10_000L, 60 * 60_000L),
    /** 1 分钟聚合，保留 24 小时。 */
    MINUTE(1, 60_000L, 24 * 60 * 60_000L),
    /** 1 小时聚合，保留 30 天。 */
    HOUR(2, 60 * 60_000L, 30L * 24 * 60 * 60_000L);

    companion object {
        fun fromCode(code: Int): Granularity = entries.first { it.code == code }
    }
}

/**
 * 一个时间桶内的流量增量。
 *
 * [mac] 为 null 表示这是整个热点的总量。
 */
@Entity(
    tableName = "traffic_samples",
    indices = [
        Index(value = ["granularity", "bucketStart"]),
        Index(value = ["mac", "granularity", "bucketStart"]),
    ],
)
data class TrafficSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mac: String? = null,
    /** 时间桶起点（已按粒度对齐）。 */
    val bucketStart: Long,
    val granularity: Int,
    /** 这个桶内的增量，不是累计值。 */
    val rxBytes: Long,
    val txBytes: Long,
)

/**
 * 流量配额状态。整表只有一行。
 *
 * 单独存不放 DataStore，是因为它要跟采样数据在同一个事务里更新。
 */
@Entity(tableName = "quota_state")
data class QuotaState(
    @PrimaryKey val id: Int = SINGLETON_ID,
    /** 当前统计周期的起点。 */
    val periodStartAt: Long = 0L,
    /** 本周期已消耗（上行 + 下行）。 */
    val consumedBytes: Long = 0L,
    /** 上一次读到的网卡累计值，用来算增量并识别计数器归零。 */
    val lastCounterRx: Long = 0L,
    val lastCounterTx: Long = 0L,
    /** 是否已经因为超限断过移动数据。 */
    val breached: Boolean = false,
    val breachedAt: Long = 0L,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/**
 * 一张 SIM 卡在当前计费周期内的用量与配额状态。
 *
 * 口径是**这张卡的全部移动数据**（含手机自己用掉的），因为运营商就是按整卡计费的，
 * 只统计经热点转发的部分会漏掉手机自用，上限永远等不到。
 */
@Entity(tableName = "sim_usage")
data class SimUsage(
    @PrimaryKey val subId: Int,
    val periodStartAt: Long = 0L,
    val consumedBytes: Long = 0L,
    /** 是否已因超限被断网。 */
    val breached: Boolean = false,
    val breachedAt: Long = 0L,

    /** 以下是这张卡的配额配置。和用量放在一起，读写都只碰一行。 */
    val quotaEnabled: Boolean = false,
    val limitBytes: Long = 0L,
    /** 对应 QuotaPeriod 的名字。存字符串是为了加档位时不用改表。 */
    val periodType: String = "MONTHLY",
    /** 自然月周期的账单日，1–28。 */
    val resetDay: Int = 1,
)

/**
 * 单个网络接口的计数基线。
 *
 * 移动网络接口（rmnet_dataN）在重连时会被销毁重建，内核计数随之归零；
 * 而且应用自己也会重启。把上次读到的值落库，才能跨这两种情况持续累加，
 * 不至于把一个完整的累计值误当成一次增量灌进去。
 */
@Entity(tableName = "iface_counters")
data class IfaceCounter(
    @PrimaryKey val iface: String,
    /** 这个接口属于哪张卡。-1 表示还没关联上。 */
    val subId: Int = -1,
    val lastRx: Long = 0L,
    val lastTx: Long = 0L,
    val updatedAt: Long = 0L,
)
