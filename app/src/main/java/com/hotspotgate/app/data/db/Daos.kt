package com.hotspotgate.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** 时间桶聚合结果。 */
data class TrafficPoint(
    val bucketStart: Long,
    val rxBytes: Long,
    val txBytes: Long,
)

/** 按设备汇总的用量。 */
data class DeviceUsage(
    val mac: String,
    val rxBytes: Long,
    val txBytes: Long,
)

@Dao
interface DeviceProfileDao {

    @Query("SELECT * FROM device_profiles ORDER BY lastSeenAt DESC")
    fun observeAll(): Flow<List<DeviceProfile>>

    @Query("SELECT * FROM device_profiles")
    suspend fun all(): List<DeviceProfile>

    @Query("SELECT * FROM device_profiles WHERE mac = :mac")
    suspend fun find(mac: String): DeviceProfile?

    @Upsert
    suspend fun upsert(profile: DeviceProfile)

    @Query("UPDATE device_profiles SET nickname = :nickname WHERE mac = :mac")
    suspend fun rename(mac: String, nickname: String?)

    @Query("UPDATE device_profiles SET tags = :tags WHERE mac = :mac")
    suspend fun setTags(mac: String, tags: String)

    @Query("UPDATE device_profiles SET groupName = :groupName WHERE mac = :mac")
    suspend fun setGroup(mac: String, groupName: String?)

    @Query("SELECT DISTINCT groupName FROM device_profiles WHERE groupName IS NOT NULL AND groupName != ''")
    suspend fun groups(): List<String>

    /**
     * 只在新证据更可信时才覆盖类型判断。
     *
     * 这样弱信号（比如主机名启发式）不会把强信号（mDNS 拿到的机型标识）冲掉。
     */
    @Query(
        """
        UPDATE device_profiles
        SET kind = :kind, kindConfidence = :confidence, kindEvidence = :evidence,
            modelIdentifier = COALESCE(:model, modelIdentifier)
        WHERE mac = :mac AND kindConfidence <= :confidence
        """
    )
    suspend fun updateKindIfBetter(
        mac: String,
        kind: DeviceKind,
        confidence: Int,
        evidence: String,
        model: String?,
    )

    /** 探测到的名字不覆盖用户自己设的昵称。 */
    @Query("UPDATE device_profiles SET detectedName = :name WHERE mac = :mac AND (detectedName IS NULL OR detectedName != :name)")
    suspend fun updateDetectedName(mac: String, name: String)

    /**
     * 把同名占用从别的设备上摘掉。
     *
     * 名字是设备自己广播的，同一时刻只该属于一台机器。谁最新宣告就归谁——
     * 这样万一解析出过张冠李戴的名字，也能在下一次广播时自动纠正过来。
     */
    @Query("UPDATE device_profiles SET detectedName = NULL WHERE detectedName = :name AND mac != :mac")
    suspend fun releaseNameFromOthers(name: String, mac: String)

    @Query("UPDATE device_profiles SET lastIp = :ip, lastSeenAt = :now, sessionStartAt = :sessionStart WHERE mac = :mac")
    suspend fun touch(mac: String, ip: String, now: Long, sessionStart: Long)

    @Query("UPDATE device_profiles SET totalRxBytes = totalRxBytes + :rx, totalTxBytes = totalTxBytes + :tx WHERE mac = :mac")
    suspend fun addUsage(mac: String, rx: Long, tx: Long)

    @Query("DELETE FROM device_profiles WHERE mac = :mac")
    suspend fun delete(mac: String)

    @Query("UPDATE device_profiles SET totalRxBytes = :rx, totalTxBytes = :tx WHERE mac = :mac")
    suspend fun setTotals(mac: String, rx: Long, tx: Long)
}

@Dao
interface TrafficDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(samples: List<TrafficSample>)

    /**
     * 累加进已有的时间桶，没有就返回 0 行（由调用方再插入）。
     * 这样同一个桶内的多次采样会合并成一条。
     */
    @Query(
        """
        UPDATE traffic_samples SET rxBytes = rxBytes + :rx, txBytes = txBytes + :tx
        WHERE granularity = :granularity AND bucketStart = :bucketStart
          AND ((mac IS NULL AND :mac IS NULL) OR mac = :mac)
        """
    )
    suspend fun accumulate(
        mac: String?,
        granularity: Int,
        bucketStart: Long,
        rx: Long,
        tx: Long,
    ): Int

    /**
     * 热点总量，按 [bucketMs] 重新分桶。
     *
     * **不按粒度过滤**：三层数据之间不重叠（细的卷进粗的之后就删了），
     * 而一段时间的数据往往横跨几层——比如「最近 24 小时」，最后一小时还在秒级层没卷上去。
     * 只查某一层的话，图的最右边那段永远是空的。
     *
     * [offsetMs] 是本地时区偏移，让桶边界落在本地的整点上（东八区的 6 小时桶从 0/6/12/18 点开始，
     * 而不是 UTC 的 8/14/20/2 点）。
     */
    @Query(
        """
        SELECT ((bucketStart + :offsetMs) / :bucketMs) * :bucketMs - :offsetMs AS bucketStart,
               SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE bucketStart >= :since AND mac IS NULL
        GROUP BY (bucketStart + :offsetMs) / :bucketMs
        ORDER BY bucketStart ASC
        """
    )
    suspend fun totalBuckets(since: Long, bucketMs: Long, offsetMs: Long): List<TrafficPoint>

    /** 单台设备，口径同 [totalBuckets]。 */
    @Query(
        """
        SELECT ((bucketStart + :offsetMs) / :bucketMs) * :bucketMs - :offsetMs AS bucketStart,
               SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE bucketStart >= :since AND mac = :mac
        GROUP BY (bucketStart + :offsetMs) / :bucketMs
        ORDER BY bucketStart ASC
        """
    )
    suspend fun deviceBuckets(mac: String, since: Long, bucketMs: Long, offsetMs: Long): List<TrafficPoint>

    /** 各设备在某时刻以来的用量，跨所有粒度层求和。 */
    @Query(
        """
        SELECT mac AS mac, SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE bucketStart >= :since AND mac IS NOT NULL
        GROUP BY mac
        ORDER BY (SUM(rxBytes) + SUM(txBytes)) DESC
        """
    )
    suspend fun usageSince(since: Long): List<DeviceUsage>

    /** 把细粒度数据卷进粗粒度桶里。 */
    @Query(
        """
        INSERT INTO traffic_samples (mac, bucketStart, granularity, rxBytes, txBytes)
        SELECT mac, (bucketStart / :bucketMs) * :bucketMs, :targetGranularity,
               SUM(rxBytes), SUM(txBytes)
        FROM traffic_samples
        WHERE granularity = :sourceGranularity AND bucketStart < :before
        GROUP BY mac, (bucketStart / :bucketMs)
        """
    )
    suspend fun rollUp(
        sourceGranularity: Int,
        targetGranularity: Int,
        bucketMs: Long,
        before: Long,
    )

    @Query("DELETE FROM traffic_samples WHERE granularity = :granularity AND bucketStart < :before")
    suspend fun prune(granularity: Int, before: Long)

    /**
     * 某个时刻以来的热点总量。
     *
     * 只看秒级和分钟级两层：下卷时细粒度数据卷进粗一级后就删掉了，两层之间不重叠；
     * 而「今天」不会超过 24 小时，碰不到小时级那一层。
     */
    @Query(
        """
        SELECT :since AS bucketStart,
               COALESCE(SUM(rxBytes), 0) AS rxBytes, COALESCE(SUM(txBytes), 0) AS txBytes
        FROM traffic_samples
        WHERE mac IS NULL AND granularity IN (0, 1) AND bucketStart >= :since
        """
    )
    suspend fun totalSince(since: Long): TrafficPoint

    @Query("DELETE FROM traffic_samples WHERE mac = :mac")
    suspend fun deleteDevice(mac: String)

    /** 每台设备在时序库里的总量，修历史数据时用来算差额。 */
    @Query(
        """
        SELECT mac AS mac, SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples WHERE mac IS NOT NULL GROUP BY mac
        """
    )
    suspend fun deviceTotals(): List<DeviceUsage>

    /**
     * 把每个设备桶压到不超过同一时刻的热点总量。
     *
     * 一台设备在某个时间段用掉的，不可能比整个热点在那段时间转发的还多；
     * 超出的部分都是旧版分设备统计算重了的（见 HotspotManager.computeDeltas 的说明）。
     */
    @Query(
        """
        UPDATE traffic_samples SET
            rxBytes = MIN(rxBytes, COALESCE((SELECT SUM(t.rxBytes) FROM traffic_samples t
                WHERE t.mac IS NULL AND t.granularity = traffic_samples.granularity
                  AND t.bucketStart = traffic_samples.bucketStart), 0)),
            txBytes = MIN(txBytes, COALESCE((SELECT SUM(t.txBytes) FROM traffic_samples t
                WHERE t.mac IS NULL AND t.granularity = traffic_samples.granularity
                  AND t.bucketStart = traffic_samples.bucketStart), 0))
        WHERE mac IS NOT NULL
        """
    )
    suspend fun clampDeviceSamplesToTotals()

    @Query("DELETE FROM traffic_samples")
    suspend fun clear()
}

@Dao
interface SimUsageDao {

    @Query("SELECT * FROM sim_usage")
    suspend fun all(): List<SimUsage>

    @Query("SELECT * FROM sim_usage WHERE subId = :subId")
    suspend fun find(subId: Int): SimUsage?

    @Upsert
    suspend fun upsert(usage: SimUsage)

    @Query("UPDATE sim_usage SET consumedBytes = consumedBytes + :delta WHERE subId = :subId")
    suspend fun addUsage(subId: Int, delta: Long)
}

@Dao
interface IfaceCounterDao {

    @Query("SELECT * FROM iface_counters")
    suspend fun all(): List<IfaceCounter>

    @Upsert
    suspend fun upsertAll(counters: List<IfaceCounter>)

    @Query("DELETE FROM iface_counters WHERE updatedAt < :before")
    suspend fun pruneStale(before: Long)
}
