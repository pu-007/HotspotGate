package com.hotspotgate.app.sim

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.data.db.GateDatabase
import com.hotspotgate.app.data.db.IfaceCounter

/** 一个移动网络接口属于哪张卡、是否计费。 */
private data class IfaceBinding(val iface: String, val subId: Int, val metered: Boolean)

/**
 * 按 SIM 卡统计移动数据用量。
 *
 * 口径是**整张卡的全部移动数据**——手机自己刷视频的、后台同步的、经热点转发的，全算在内。
 * 运营商就是这么计费的，只统计热点转发的部分会漏掉大头，80G 的闸永远等不到。
 *
 * 实现上没走 NetworkStatsManager：Android 11 起它的 `subscriberId` 必须传 null，
 * 拿不到 IMSI 也就没法按卡区分，而且还要 PACKAGE_USAGE_STATS 这种特殊授权。
 * 这里改成两步：
 * 1. `dumpsys netstats` 的 Active interfaces 段直接给出 `iface → subId` 映射；
 * 2. 再去读内核的 `/sys/class/net/<iface>/statistics`，按 subId 聚合。
 *
 * 只统计 `metered=true` 的接口——`metered=false` 的那条通常是 IMS 信令专用 APN，
 * 运营商不计流量，算进去会虚高。
 */
class SimTrafficTracker(context: Context) {

    private val usageDao = GateDatabase.get(context).simUsage()
    private val counterDao = GateDatabase.get(context).ifaceCounters()

    /** 接口与卡的绑定关系变化很慢，没必要每轮都跑一次 dumpsys。 */
    private var bindings: List<IfaceBinding> = emptyList()
    private var bindingsRefreshedAt = 0L

    /**
     * 采集一轮，返回各张卡本轮新增的字节数。
     *
     * @return subId -> 本轮增量
     */
    suspend fun sample(): Map<Int, Long> {
        val now = System.currentTimeMillis()
        refreshBindingsIfNeeded(now)
        if (bindings.isEmpty()) return emptyMap()

        val counters = readCounters(bindings.map { it.iface })
        if (counters.isEmpty()) return emptyMap()

        val previous = counterDao.all().associateBy { it.iface }
        val deltas = mutableMapOf<Int, Long>()
        val updated = ArrayList<IfaceCounter>(counters.size)

        for (binding in bindings) {
            val current = counters[binding.iface] ?: continue
            val last = previous[binding.iface]

            // 接口重连或应用重启后第一次见到它，都不能把累计值当成增量
            val delta = when {
                last == null || last.subId != binding.subId -> 0L
                current.rx < last.lastRx || current.tx < last.lastTx -> {
                    // 计数器归零说明接口被重建了，这一轮就从新基线重新开始算
                    Logx.d("接口 ${binding.iface} 计数归零，重设基线")
                    current.rx + current.tx
                }
                else -> (current.rx - last.lastRx) + (current.tx - last.lastTx)
            }

            if (delta > 0) {
                deltas[binding.subId] = (deltas[binding.subId] ?: 0L) + delta
            }
            updated += IfaceCounter(
                iface = binding.iface,
                subId = binding.subId,
                lastRx = current.rx,
                lastTx = current.tx,
                updatedAt = now,
            )
        }

        if (updated.isNotEmpty()) counterDao.upsertAll(updated)
        // 很久没出现过的接口（换卡、制式切换后消失）没必要一直留着
        counterDao.pruneStale(now - STALE_IFACE_MS)

        return deltas
    }

    /** 累计值。跨热点重启、跨关机都连续。 */
    suspend fun addUsage(subId: Int, delta: Long) {
        if (delta <= 0) return
        val existing = usageDao.find(subId)
        if (existing == null) {
            usageDao.upsert(
                com.hotspotgate.app.data.db.SimUsage(
                    subId = subId,
                    periodStartAt = System.currentTimeMillis(),
                    consumedBytes = delta,
                )
            )
        } else {
            usageDao.addUsage(subId, delta)
        }
    }

    private data class Counter(val rx: Long, val tx: Long)

    /** 一次命令读完所有接口的计数，避免每个接口开一次 su。 */
    private suspend fun readCounters(ifaces: List<String>): Map<String, Counter> {
        if (ifaces.isEmpty()) return emptyMap()

        val command = ifaces.joinToString("; ") { iface ->
            "echo \"$iface \$(cat /sys/class/net/$iface/statistics/rx_bytes 2>/dev/null || echo -1) " +
                "\$(cat /sys/class/net/$iface/statistics/tx_bytes 2>/dev/null || echo -1)\""
        }
        val result = RootShell.slow.exec(command)
        if (!result.ok) return emptyMap()

        return result.stdout.mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 3) return@mapNotNull null
            val rx = parts[1].toLongOrNull() ?: return@mapNotNull null
            val tx = parts[2].toLongOrNull() ?: return@mapNotNull null
            if (rx < 0 || tx < 0) return@mapNotNull null
            parts[0] to Counter(rx, tx)
        }.toMap()
    }

    private suspend fun refreshBindingsIfNeeded(now: Long) {
        if (bindings.isNotEmpty() && now - bindingsRefreshedAt < BINDING_TTL_MS) return

        val result = RootShell.slow.exec(
            // 同样不能用 {n,m}，toybox grep 不支持；整行取出在 Kotlin 里解析
            "dumpsys netstats 2>/dev/null | sed -n '/^Active interfaces:/,/^Active UID interfaces:/p' | grep -E 'iface=(rmnet|ccmni)' || true",
            timeoutMs = 15_000,
        )
        if (!result.ok) return

        val parsed = result.stdout.mapNotNull { line ->
            val iface = IFACE_REGEX.find(line)?.groupValues?.get(1) ?: return@mapNotNull null
            val subId = SUBID_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val metered = METERED_REGEX.find(line)?.groupValues?.get(1) == "true"
            IfaceBinding(iface, subId, metered)
        }
            // 同一个接口可能在 Active / Active UID 两段里各出现一次
            .distinctBy { it.iface }
            // 只算计费接口：metered=false 的那条一般是 IMS 专用 APN，不产生话费
            .filter { it.metered && it.subId >= 0 }

        bindingsRefreshedAt = now
        if (parsed != bindings) {
            bindings = parsed
            Logx.d("移动接口绑定：${parsed.joinToString { "${it.iface}->sub${it.subId}" }}")
        }
    }

    private companion object {
        val IFACE_REGEX = Regex("""iface=([a-z_0-9]+)""")
        val SUBID_REGEX = Regex("""subId=(-?\d+)""")
        val METERED_REGEX = Regex("""metered=(true|false)""")

        /** 接口绑定关系的缓存时长。 */
        const val BINDING_TTL_MS = 60_000L
        /** 超过这么久没再出现的接口记录直接清掉。 */
        const val STALE_IFACE_MS = 7L * 24 * 60 * 60_000
    }
}
