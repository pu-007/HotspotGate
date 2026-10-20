package com.hotspotgate.app.sim

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.db.GateDatabase
import com.hotspotgate.app.data.db.SimUsage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

/**
 * SIM 卡的统一管理入口。
 *
 * 把「读状态、算用量、判超限、断网」串成一条链：
 * 每轮采样先累加各卡的流量，再逐卡检查是否越过上限，越过就只断那一张卡的数据。
 */
class SimManager(context: Context) {

    private val usageDao = GateDatabase.get(context).simUsage()
    private val tracker = SimTrafficTracker(context)

    /** 最近一次读到的卡片状态，供界面直接取用。 */
    @Volatile
    var cards: List<SimCard> = emptyList()
        private set

    /** SIM 状态变化很慢，没必要跟着热点轮询那么勤。 */
    private var lastReadAt = 0L
    private var lastSnapshots: List<SimSnapshot> = emptyList()

    /**
     * 采集一轮。
     *
     * @param forceRead 刚改完数据开关、制式之类的操作后传 true，立刻重读卡片信息，
     *                  不然界面要等下一个读卡周期才看得到变化
     * @return 本轮因超限而被断网的卡，用于发通知
     */
    suspend fun refresh(forceRead: Boolean = false): List<SimCard> =
        refreshMutex.withLock { refreshLocked(forceRead) }

    /**
     * 采样循环和「改完立刻回读」可能同时进来。流量增量是拿两次读数相减算的，
     * 两个协程交错着读，同一段流量就会被记两遍，所以整轮串行。
     */
    private val refreshMutex = Mutex()

    private suspend fun refreshLocked(forceRead: Boolean): List<SimCard> {
        val now = System.currentTimeMillis()

        // 卡信息（运营商、信号、制式）读得比流量稀疏一些
        if (forceRead || now - lastReadAt >= READ_INTERVAL_MS || lastSnapshots.isEmpty()) {
            val snapshots = runCatching { SimReader.read() }.getOrElse {
                Logx.w("读取 SIM 状态失败", it)
                emptyList()
            }
            if (snapshots.isNotEmpty()) {
                lastSnapshots = snapshots
                lastReadAt = now
            }
        }
        if (lastSnapshots.isEmpty()) {
            cards = emptyList()
            return emptyList()
        }

        // 流量每轮都采，否则接口重连时容易漏掉一整段
        val deltas = runCatching { tracker.sample() }.getOrElse {
            Logx.w("SIM 流量采样失败", it)
            emptyMap()
        }
        deltas.forEach { (subId, delta) -> tracker.addUsage(subId, delta) }

        val breachedNow = mutableListOf<SimCard>()
        val result = lastSnapshots.map { snapshot ->
            val usage = ensureUsageRow(snapshot.subId, now)
            val rolled = rollPeriodIfNeeded(usage, now)

            val card = rolled.toCard(snapshot)
            if (shouldBreach(rolled)) {
                breachedNow += card
            }
            card
        }

        cards = result

        // 断网放在最后统一做，避免在遍历里做耗时操作
        breachedNow.forEach { card ->
            Logx.w("SIM ${card.subId} 流量达到上限，关闭该卡移动数据")
            val outcome = SimController.setDataEnabled(card.subId, false)
            markBreached(card.subId, now, success = outcome is SimActionResult.Success)
        }

        return breachedNow
    }

    /** 配额设置。传 null 表示不改动该项。 */
    suspend fun updateQuota(
        subId: Int,
        enabled: Boolean? = null,
        limitBytes: Long? = null,
        period: QuotaPeriod? = null,
        resetDay: Int? = null,
    ) {
        val now = System.currentTimeMillis()
        val existing = ensureUsageRow(subId, now)
        usageDao.upsert(
            existing.copy(
                quotaEnabled = enabled ?: existing.quotaEnabled,
                limitBytes = limitBytes ?: existing.limitBytes,
                periodType = period?.name ?: existing.periodType,
                resetDay = resetDay?.coerceIn(1, 28) ?: existing.resetDay,
            )
        )
    }

    /**
     * 手动把已用量设成指定值。
     *
     * 应用往往是用了一段时间之后才装上的，之前那部分流量它无从得知；
     * 从运营商 App 查到真实用量后填进来，配额才算得准。
     * 周期起点保持不变——这只是校准数字，不是开新周期。
     */
    suspend fun setUsage(subId: Int, bytes: Long) {
        val now = System.currentTimeMillis()
        val existing = ensureUsageRow(subId, now)
        val value = bytes.coerceAtLeast(0)
        val stillOverLimit = existing.quotaEnabled &&
            existing.limitBytes > 0 &&
            value >= existing.limitBytes

        usageDao.upsert(
            existing.copy(
                consumedBytes = value,
                // 校准到额度以下就把熔断标记撤掉，否则明明还有额度却一直断着
                breached = existing.breached && stillOverLimit,
                breachedAt = if (existing.breached && stillOverLimit) existing.breachedAt else 0,
            )
        )
        if (existing.breached && !stillOverLimit) {
            SimController.setDataEnabled(subId, true)
        }
        Logx.i("SIM $subId 用量已校准为 $value 字节")
    }

    /** 手动清零某张卡本周期的用量，并恢复它的数据。 */
    suspend fun resetUsage(subId: Int) {
        val now = System.currentTimeMillis()
        val existing = ensureUsageRow(subId, now)
        usageDao.upsert(
            existing.copy(
                periodStartAt = now,
                consumedBytes = 0,
                breached = false,
                breachedAt = 0,
            )
        )
        SimController.setDataEnabled(subId, true)
        Logx.i("SIM $subId 用量已重置")
    }

    /** 超限断网后临时恢复。不清零，所以还会再次触发。 */
    suspend fun restoreData(subId: Int): SimActionResult {
        val result = SimController.setDataEnabled(subId, true)
        if (result is SimActionResult.Success) {
            val existing = usageDao.find(subId) ?: return result
            usageDao.upsert(existing.copy(breached = false))
        }
        return result
    }

    suspend fun setPreference(subId: Int, slotIndex: Int, preference: NetworkPreference) =
        SimController.setNetworkPreference(subId, slotIndex, preference)

    suspend fun setDefaultData(subId: Int) = SimController.setDefaultDataSub(subId)

    suspend fun setDataEnabled(subId: Int, enabled: Boolean) =
        SimController.setDataEnabled(subId, enabled)

    private suspend fun ensureUsageRow(subId: Int, now: Long): SimUsage {
        usageDao.find(subId)?.let { return it }
        val fresh = SimUsage(subId = subId, periodStartAt = now)
        usageDao.upsert(fresh)
        return fresh
    }

    /** 周期到点就清零重来。 */
    private suspend fun rollPeriodIfNeeded(usage: SimUsage, now: Long): SimUsage {
        val period = runCatching { QuotaPeriod.valueOf(usage.periodType) }
            .getOrDefault(QuotaPeriod.MONTHLY)
        val start = periodStartFor(period, usage, now)
        if (start <= usage.periodStartAt) return usage

        Logx.i("SIM ${usage.subId} 进入新计费周期，用量清零")
        val rolled = usage.copy(
            periodStartAt = start,
            consumedBytes = 0,
            breached = false,
            breachedAt = 0,
        )
        usageDao.upsert(rolled)
        // 新周期自动恢复上网，否则用户会一直断着
        if (usage.breached) SimController.setDataEnabled(usage.subId, true)
        return rolled
    }

    private fun shouldBreach(usage: SimUsage): Boolean =
        usage.quotaEnabled &&
            !usage.breached &&
            usage.limitBytes > 0 &&
            usage.consumedBytes >= usage.limitBytes

    private suspend fun markBreached(subId: Int, now: Long, success: Boolean) {
        val existing = usageDao.find(subId) ?: return
        // 断网命令没成功也照样记上，免得每轮都重试个不停
        usageDao.upsert(existing.copy(breached = true, breachedAt = now))
        if (!success) Logx.w("SIM $subId 断网命令未生效，但已标记为超限")
    }

    private fun SimUsage.toCard(snapshot: SimSnapshot): SimCard {
        val period = runCatching { QuotaPeriod.valueOf(periodType) }
            .getOrDefault(QuotaPeriod.MONTHLY)
        return SimCard(
            subId = snapshot.subId,
            slotIndex = snapshot.slotIndex,
            carrierName = snapshot.carrierName,
            displayName = snapshot.displayName,
            generation = snapshot.generation,
            signalLevel = snapshot.signalLevel,
            signalDbm = snapshot.signalDbm,
            isDefaultData = snapshot.isDefaultData,
            dataEnabled = snapshot.dataEnabled,
            inService = snapshot.inService,
            preference = snapshot.preference,
            radioDegraded = snapshot.radioDegraded,
            radioSummary = snapshot.radioSummary,
            consumedBytes = consumedBytes,
            limitBytes = limitBytes,
            quotaEnabled = quotaEnabled,
            breached = breached,
            periodStartAt = periodStartAt,
            periodEndAt = periodEndFor(period, periodStartAt),
            period = period,
            resetDay = resetDay,
        )
    }

    private fun periodStartFor(period: QuotaPeriod, usage: SimUsage, now: Long): Long =
        when (period) {
            QuotaPeriod.MONTHLY -> Calendar.getInstance().apply {
                timeInMillis = now
                val day = usage.resetDay.coerceIn(1, 28)
                // 还没到本月账单日，说明当前周期是从上个月那天开始的
                if (get(Calendar.DAY_OF_MONTH) < day) add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            QuotaPeriod.ROLLING_30D -> {
                val previous = usage.periodStartAt
                if (previous <= 0) now else {
                    val elapsed = now - previous
                    if (elapsed >= ROLLING_MS) previous + (elapsed / ROLLING_MS) * ROLLING_MS
                    else previous
                }
            }

            QuotaPeriod.MANUAL -> usage.periodStartAt.takeIf { it > 0 } ?: now
        }

    private fun periodEndFor(period: QuotaPeriod, start: Long): Long = when (period) {
        QuotaPeriod.MONTHLY -> Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.MONTH, 1)
        }.timeInMillis

        QuotaPeriod.ROLLING_30D -> start + ROLLING_MS
        QuotaPeriod.MANUAL -> 0L
    }

    private companion object {
        /** 读卡信息要跑两次 dumpsys，信号格数又不需要秒级刷新，十秒一次足够。 */
        const val READ_INTERVAL_MS = 10_000L
        const val ROLLING_MS = 30L * 24 * 60 * 60_000
    }
}
