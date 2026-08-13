package com.hotspotgate.app.hotspot

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.db.GateDatabase
import com.hotspotgate.app.data.db.QuotaState
import com.hotspotgate.app.sim.SimActionResult
import com.hotspotgate.app.sim.SimController
import com.hotspotgate.app.sim.SimReader
import java.util.Calendar

/** 配额当前状况，给界面用。 */
data class QuotaSnapshot(
    val enabled: Boolean,
    val limitBytes: Long,
    val consumedBytes: Long,
    val periodStartAt: Long,
    val periodEndAt: Long,
    val breached: Boolean,
    val breachedAt: Long,
) {
    val remainingBytes: Long get() = (limitBytes - consumedBytes).coerceAtLeast(0)
    val usedRatio: Float
        get() = if (limitBytes <= 0) 0f else (consumedBytes.toFloat() / limitBytes).coerceIn(0f, 1f)
}

/**
 * 流量配额与自动熔断。
 *
 * 统计口径是**经热点转发的总量**（AP 网卡上下行之和）。累计值落库，
 * 所以热点重开、手机重启都不会清零。
 *
 * 达到上限后逐卡关闭移动数据：热点本身不关，已连接的设备仍在局域网里，
 * 只是没有外网——这样比直接断 Wi-Fi 温和得多，用户还能打开 Web 后台看到发生了什么。
 */
class QuotaManager(context: Context) {

    private val dao = GateDatabase.get(context).quota()

    /** 缓存最近一次状态，避免界面每次读都打数据库。 */
    @Volatile
    private var cached: QuotaState? = null

    /**
     * 用网卡累计值推进配额。
     *
     * @param counterRx 网卡累计下行（原始累计值，不是增量）
     * @param counterTx 网卡累计上行
     * @return 本次是否刚刚触发熔断
     */
    suspend fun advance(config: HotspotConfig, counterRx: Long, counterTx: Long): Boolean {
        val now = System.currentTimeMillis()
        var state = dao.get() ?: QuotaState(periodStartAt = periodStartFor(config, now)).also {
            dao.upsert(it)
        }

        // 周期到了先归零，再累加本次增量
        val periodStart = periodStartFor(config, now)
        if (periodStart > state.periodStartAt) {
            Logx.i("流量配额进入新周期，累计清零")
            state = state.copy(
                periodStartAt = periodStart,
                consumedBytes = 0,
                breached = false,
                breachedAt = 0,
            )
            // 新周期自动恢复移动数据，否则用户会一直没网
            if (config.quotaEnabled) restoreMobileData()
        }

        // 网卡重建时计数器归零，这一轮的增量按 0 算，避免把累计值当成增量灌进去
        val deltaRx = (counterRx - state.lastCounterRx).let { if (it < 0) 0 else it }
        val deltaTx = (counterTx - state.lastCounterTx).let { if (it < 0) 0 else it }

        val consumed = state.consumedBytes + deltaRx + deltaTx
        var breached = state.breached
        var breachedAt = state.breachedAt
        var justBreached = false

        if (config.quotaEnabled && !breached && config.quotaLimitBytes > 0 &&
            consumed >= config.quotaLimitBytes
        ) {
            breached = true
            breachedAt = now
            justBreached = true
        }

        val updated = state.copy(
            consumedBytes = consumed,
            lastCounterRx = counterRx,
            lastCounterTx = counterTx,
            breached = breached,
            breachedAt = breachedAt,
        )
        dao.upsert(updated)
        cached = updated

        if (justBreached) {
            Logx.w("流量已达上限（${consumed / 1024 / 1024} MB），关闭移动数据")
            disableMobileData()
        }
        return justBreached
    }

    suspend fun snapshot(config: HotspotConfig): QuotaSnapshot {
        val state = cached ?: dao.get() ?: QuotaState(
            periodStartAt = periodStartFor(config, System.currentTimeMillis())
        )
        cached = state
        return QuotaSnapshot(
            enabled = config.quotaEnabled,
            limitBytes = config.quotaLimitBytes,
            consumedBytes = state.consumedBytes,
            periodStartAt = state.periodStartAt,
            periodEndAt = periodEndFor(config, state.periodStartAt),
            breached = state.breached,
            breachedAt = state.breachedAt,
        )
    }

    /** 手动重置本周期用量，并恢复移动数据。 */
    suspend fun reset(config: HotspotConfig) {
        val now = System.currentTimeMillis()
        val state = dao.get() ?: QuotaState()
        val updated = state.copy(
            periodStartAt = now,
            consumedBytes = 0,
            breached = false,
            breachedAt = 0,
        )
        dao.upsert(updated)
        cached = updated
        restoreMobileData()
        Logx.i("流量配额已手动重置")
    }

    /** 熔断后用户想临时恢复上网时调用。不清零用量，所以还会再次触发。 */
    suspend fun restoreMobileDataOnly() {
        restoreMobileData()
        val state = dao.get() ?: return
        val updated = state.copy(breached = false)
        dao.upsert(updated)
        cached = updated
    }

    private suspend fun disableMobileData() = setMobileData(enabled = false)

    private suspend fun restoreMobileData() = setMobileData(enabled = true)

    /**
     * 逐卡开关移动数据。
     *
     * 这里是**总量**熔断，所以每张卡都要动。以前用的是 `svc data disable`，
     * 那条命令只认默认数据卡——双卡时另一张卡照样在跑流量，熔断等于漏了一半。
     */
    private suspend fun setMobileData(enabled: Boolean) {
        val subIds = runCatching { SimReader.read().map { it.subId } }
            .getOrElse {
                Logx.w("读取 SIM 列表失败，无法逐卡开关移动数据", it)
                emptyList()
            }
        if (subIds.isEmpty()) {
            Logx.w("没有读到任何 SIM，移动数据${if (enabled) "恢复" else "熔断"}未执行")
            return
        }
        subIds.forEach { subId ->
            val outcome = SimController.setDataEnabled(subId, enabled)
            if (outcome is SimActionResult.Failure) {
                Logx.w("SIM $subId 移动数据${if (enabled) "恢复" else "关闭"}失败：${outcome.reason}")
            }
        }
    }

    /** 按配置算出当前周期的起点。 */
    private fun periodStartFor(config: HotspotConfig, now: Long): Long = when (config.quotaPeriod) {
        QuotaPeriod.MONTHLY -> {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = now
                val resetDay = config.quotaResetDay.coerceIn(1, 28)
                // 还没到本月的重置日，那当前周期是从上个月的重置日开始的
                if (get(Calendar.DAY_OF_MONTH) < resetDay) add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, resetDay)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            calendar.timeInMillis
        }

        QuotaPeriod.ROLLING_30D -> {
            val previous = cached?.periodStartAt ?: 0L
            if (previous <= 0L) {
                now
            } else {
                // 跨了几个整周期就往前推几个，中间停机没运行也能对齐
                val period = ROLLING_PERIOD_MS
                val elapsed = now - previous
                if (elapsed >= period) previous + (elapsed / period) * period else previous
            }
        }

        // 手动模式永不自动推进
        QuotaPeriod.MANUAL -> cached?.periodStartAt?.takeIf { it > 0 } ?: now
    }

    private fun periodEndFor(config: HotspotConfig, periodStart: Long): Long =
        when (config.quotaPeriod) {
            QuotaPeriod.MONTHLY -> Calendar.getInstance().apply {
                timeInMillis = periodStart
                add(Calendar.MONTH, 1)
            }.timeInMillis

            QuotaPeriod.ROLLING_30D -> periodStart + ROLLING_PERIOD_MS
            QuotaPeriod.MANUAL -> 0L
        }

    private companion object {
        const val ROLLING_PERIOD_MS = 30L * 24 * 60 * 60_000
    }
}
