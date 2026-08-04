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

    @Query("UPDATE device_profiles SET lastIp = :ip, lastSeenAt = :now WHERE mac = :mac")
    suspend fun touch(mac: String, ip: String, now: Long)

    @Query("UPDATE device_profiles SET totalRxBytes = totalRxBytes + :rx, totalTxBytes = totalTxBytes + :tx WHERE mac = :mac")
    suspend fun addUsage(mac: String, rx: Long, tx: Long)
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

    @Query(
        """
        SELECT bucketStart, SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE granularity = :granularity AND bucketStart >= :since
          AND (:mac IS NULL OR mac = :mac)
        GROUP BY bucketStart
        ORDER BY bucketStart ASC
        """
    )
    suspend fun series(granularity: Int, since: Long, mac: String?): List<TrafficPoint>

    /** 总量序列（mac 为 null 的那些行）。 */
    @Query(
        """
        SELECT bucketStart, SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE granularity = :granularity AND bucketStart >= :since AND mac IS NULL
        GROUP BY bucketStart
        ORDER BY bucketStart ASC
        """
    )
    suspend fun totalSeries(granularity: Int, since: Long): List<TrafficPoint>

    @Query(
        """
        SELECT mac AS mac, SUM(rxBytes) AS rxBytes, SUM(txBytes) AS txBytes
        FROM traffic_samples
        WHERE granularity = :granularity AND bucketStart >= :since AND mac IS NOT NULL
        GROUP BY mac
        ORDER BY (SUM(rxBytes) + SUM(txBytes)) DESC
        """
    )
    suspend fun usageByDevice(granularity: Int, since: Long): List<DeviceUsage>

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

    @Query("DELETE FROM traffic_samples")
    suspend fun clear()
}

@Dao
interface QuotaDao {

    @Query("SELECT * FROM quota_state WHERE id = ${QuotaState.SINGLETON_ID}")
    suspend fun get(): QuotaState?

    @Query("SELECT * FROM quota_state WHERE id = ${QuotaState.SINGLETON_ID}")
    fun observe(): Flow<QuotaState?>

    @Upsert
    suspend fun upsert(state: QuotaState)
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
