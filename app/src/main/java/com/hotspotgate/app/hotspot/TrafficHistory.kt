package com.hotspotgate.app.hotspot

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.db.GateDatabase
import com.hotspotgate.app.data.db.Granularity
import com.hotspotgate.app.data.db.TrafficPoint
import com.hotspotgate.app.data.db.TrafficSample

/** 一次采样中，某台设备的流量增量。 */
data class UsageDelta(val mac: String, val rx: Long, val tx: Long)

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

    /** 查询某段时间的序列。[mac] 为 null 表示查热点总量。 */
    suspend fun series(rangeMs: Long, mac: String? = null): List<TrafficPoint> {
        val granularity = pickGranularity(rangeMs)
        val since = System.currentTimeMillis() - rangeMs
        return if (mac == null) {
            dao.totalSeries(granularity.code, since)
        } else {
            dao.series(granularity.code, since, mac)
        }
    }

    /** 查询某段时间内各设备的用量排行。 */
    suspend fun usageByDevice(rangeMs: Long) =
        dao.usageByDevice(pickGranularity(rangeMs).code, System.currentTimeMillis() - rangeMs)

    /** 这次查询该用哪个粒度：范围越大用越粗的，保证返回点数可控。 */
    private fun pickGranularity(rangeMs: Long): Granularity = when {
        rangeMs <= Granularity.RAW.retentionMs -> Granularity.RAW
        rangeMs <= Granularity.MINUTE.retentionMs -> Granularity.MINUTE
        else -> Granularity.HOUR
    }

    /** 下卷 + 清理。每 5 分钟跑一次就够。 */
    private suspend fun maintain(now: Long) {
        if (now - lastMaintenanceAt < MAINTENANCE_INTERVAL_MS) return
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

    private fun align(timestamp: Long, bucketMs: Long): Long = timestamp / bucketMs * bucketMs

    private companion object {
        const val MAINTENANCE_INTERVAL_MS = 5 * 60_000L
    }
}
