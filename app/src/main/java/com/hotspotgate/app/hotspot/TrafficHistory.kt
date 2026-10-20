package com.hotspotgate.app.hotspot

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.db.GateDatabase
import com.hotspotgate.app.data.db.Granularity
import com.hotspotgate.app.data.db.TrafficPoint
import com.hotspotgate.app.data.db.TrafficSample
import com.hotspotgate.app.data.db.DeviceUsage
import java.util.Calendar
import java.util.TimeZone

/** 一次采样中，某台设备的流量增量。 */
data class UsageDelta(val mac: String, val rx: Long, val tx: Long)

/**
 * 图表的时间范围，以及每个范围用多大的桶。
 *
 * 桶的大小按「一张图六十到一百二十个点」来挑：点太少曲线是折的，太多在手机上挤成一团，
 * 而且每个桶都至少跟数据本身的粒度一样粗，不会出现粗数据被切碎后的锯齿。
 */
enum class ChartRange(val key: String, val label: String, val spanMs: Long, val bucketMs: Long) {
    HOUR("1h", "1 小时", 60 * MINUTE_MS, MINUTE_MS),
    SIX_HOURS("6h", "6 小时", 6 * 60 * MINUTE_MS, 5 * MINUTE_MS),
    DAY("24h", "24 小时", 24 * 60 * MINUTE_MS, 15 * MINUTE_MS),
    WEEK("7d", "7 天", 7 * 24 * 60 * MINUTE_MS, 2 * 60 * MINUTE_MS),
    MONTH("30d", "30 天", 30L * 24 * 60 * MINUTE_MS, 6 * 60 * MINUTE_MS);

    companion object {
        fun fromKey(key: String?): ChartRange = entries.firstOrNull { it.key == key } ?: HOUR
    }
}

/** 补齐了空桶的序列：[points] 从旧到新，个数固定，没有流量的桶是 0。 */
data class ChartSeries(val bucketMs: Long, val points: List<TrafficPoint>)

private const val MINUTE_MS = 60_000L

/**
 * 流量时序库。
 *
 * 存的是**增量**不是累计值：这样查任意时间段只要 SUM，画趋势图也不用做差分。
 *
 * 三级粒度按时间自动下卷，越老的数据越粗：
 * 10 秒（留 1 小时）→ 1 分钟（留 24 小时）→ 1 小时（留 30 天）。
 * 不这么做的话，10 台设备按 3 秒采样一个月能攒出上千万行。
 */
class TrafficHistory(context: Context) {

    private val dao = GateDatabase.get(context).traffic()
    private val profiles = GateDatabase.get(context).deviceProfiles()

    /** 上次下卷的时间，避免每轮采样都去跑聚合。 */
    private var lastMaintenanceAt = 0L

    /**
     * 记录一次采样。
     *
     * @param totalRx 本次采样周期内热点总下行增量
     * @param totalTx 总上行增量
     * @param perDevice 各设备增量，读不到分设备数据时传空
     */
    suspend fun record(totalRx: Long, totalTx: Long, perDevice: List<UsageDelta>) {
        if (totalRx <= 0 && totalTx <= 0 && perDevice.isEmpty()) return

        val now = System.currentTimeMillis()
        val bucket = align(now, Granularity.RAW.bucketMs)

        if (totalRx > 0 || totalTx > 0) {
            upsertBucket(null, bucket, totalRx, totalTx)
        }
        perDevice.forEach { delta ->
            if (delta.rx > 0 || delta.tx > 0) {
                upsertBucket(delta.mac, bucket, delta.rx, delta.tx)
            }
        }

        maintain(now)
    }

    /** 先尝试累加到已有桶，没有再插入——同一个桶内多次采样合并成一行。 */
    private suspend fun upsertBucket(mac: String?, bucketStart: Long, rx: Long, tx: Long) {
        val updated = dao.accumulate(mac, Granularity.RAW.code, bucketStart, rx, tx)
        if (updated == 0) {
            dao.insertAll(
                listOf(
                    TrafficSample(
                        mac = mac,
                        bucketStart = bucketStart,
                        granularity = Granularity.RAW.code,
                        rxBytes = rx,
                        txBytes = tx,
                    )
                )
            )
        }
    }

    /**
     * 画图用的序列。[mac] 为 null 表示热点总量。
     *
     * 桶按本地时区对齐，空桶补零——前端不用再操心「这段时间没数据是断线还是没流量」，
     * 横轴也永远是等距的。
     */
    suspend fun chart(range: ChartRange, mac: String? = null): ChartSeries {
        val now = System.currentTimeMillis()
        val offset = TimeZone.getDefault().getOffset(now).toLong()
        val bucket = range.bucketMs
        val count = (range.spanMs / bucket).toInt()
        val newest = alignLocal(now, bucket, offset)
        val oldest = newest - (count - 1) * bucket

        val rows = if (mac == null) {
            dao.totalBuckets(oldest, bucket, offset)
        } else {
            dao.deviceBuckets(mac, oldest, bucket, offset)
        }
        val byStart = rows.associateBy { it.bucketStart }
        val points = List(count) { index ->
            val start = oldest + index * bucket
            byStart[start] ?: TrafficPoint(start, 0, 0)
        }
        return ChartSeries(bucket, points)
    }

    /** 各设备在这个范围内的用量排行。 */
    suspend fun usage(range: ChartRange): List<DeviceUsage> =
        dao.usageSince(System.currentTimeMillis() - range.spanMs)

    /** 今天零点（本地时间）以来的热点总量。 */
    suspend fun today(): TrafficPoint = dao.totalSince(startOfToday())

    /** 忘记设备时连同它的历史一起删，排行里就不会再冒出一个查无此人的 MAC。 */
    suspend fun forgetDevice(mac: String) = dao.deleteDevice(mac)

    private fun alignLocal(timestamp: Long, bucketMs: Long, offset: Long): Long =
        (timestamp + offset) / bucketMs * bucketMs - offset

    /** 下卷 + 清理。每 5 分钟跑一次就够。 */
    private suspend fun maintain(now: Long) {
        if (now - lastMaintenanceAt < Limits.MAINTENANCE_INTERVAL_MS) return
        lastMaintenanceAt = now

        runCatching {
            // RAW 超过保留期的部分，先卷进分钟桶再删掉
            val rawCutoff = now - Granularity.RAW.retentionMs
            dao.rollUp(
                sourceGranularity = Granularity.RAW.code,
                targetGranularity = Granularity.MINUTE.code,
                bucketMs = Granularity.MINUTE.bucketMs,
                before = rawCutoff,
            )
            dao.prune(Granularity.RAW.code, rawCutoff)

            val minuteCutoff = now - Granularity.MINUTE.retentionMs
            dao.rollUp(
                sourceGranularity = Granularity.MINUTE.code,
                targetGranularity = Granularity.HOUR.code,
                bucketMs = Granularity.HOUR.bucketMs,
                before = minuteCutoff,
            )
            dao.prune(Granularity.MINUTE.code, minuteCutoff)

            dao.prune(Granularity.HOUR.code, now - Granularity.HOUR.retentionMs)
        }.onFailure { Logx.w("流量历史维护失败", it) }
    }

    suspend fun clear() = dao.clear()

    /**
     * 修掉旧版分设备统计算重的流量（一次性）。
     *
     * 旧版按 IP 计数、按 MAC 记基线：同一台设备在邻居表里挂着两个 IP 时（Windows 的 169.254 链路本地地址），
     * 两轮之间换一个 IP，就会把整段累计值当成一次增量加进来——实测有台电脑被记成了 22 TB。
     * 修法是把每个设备桶压到不超过同一时刻的热点总量，再按压掉的差额修正设备档案里的累计值。
     * 时序库只留 30 天，更早的部分无从核对，就不动了。
     */
    suspend fun repairInflatedDeviceUsage() {
        val before = dao.deviceTotals().associateBy { it.mac }
        dao.clampDeviceSamplesToTotals()
        val after = dao.deviceTotals().associateBy { it.mac }

        var fixed = 0
        profiles.all().forEach { profile ->
            val old = before[profile.mac] ?: return@forEach
            val new = after[profile.mac] ?: return@forEach
            val rxCut = old.rxBytes - new.rxBytes
            val txCut = old.txBytes - new.txBytes
            if (rxCut <= 0 && txCut <= 0) return@forEach
            profiles.setTotals(
                profile.mac,
                (profile.totalRxBytes - rxCut).coerceAtLeast(new.rxBytes),
                (profile.totalTxBytes - txCut).coerceAtLeast(new.txBytes),
            )
            fixed++
        }
        if (fixed > 0) Logx.i("已修正 $fixed 台设备被算重的历史流量")
    }

    private fun align(timestamp: Long, bucketMs: Long): Long = timestamp / bucketMs * bucketMs

    companion object {
        /** 本地时间今天零点。 */
        fun startOfToday(now: Long = System.currentTimeMillis()): Long =
            Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }

    private object Limits {
        const val MAINTENANCE_INTERVAL_MS = 5 * 60_000L
    }
}
