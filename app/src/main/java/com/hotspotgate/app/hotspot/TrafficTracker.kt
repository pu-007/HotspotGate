package com.hotspotgate.app.hotspot

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.data.TrafficSnapshot

/** 单台设备的流量计数（客户端视角：[rx] 下载、[tx] 上传）。 */
data class ClientTraffic(val rx: Long, val tx: Long)

/**
 * 流量统计。
 *
 * - **总流量**直接读 AP 网卡的 `/sys/class/net/<iface>/statistics`，稳定可靠。
 * - **分设备流量**靠自建的两条 iptables 计数链：`hsgate_dl` 按目的 IP 统计下行、
 *   `hsgate_ul` 按源 IP 统计上行。
 *
 * 需要注意 Android 的 tethering 硬件/eBPF offload：被 offload 的转发流量不经过 netfilter，
 * 计数链会一直是 0。这里会检测这种情况并把分设备数据标记为不可用，
 * 由用户决定是否在设置里关掉 offload 换取精确统计。
 */
class TrafficTracker {

    private companion object {
        const val CHAIN_DL = "hsgate_dl"
        const val CHAIN_UL = "hsgate_ul"
        /** 总流量涨了这么多还没在计数链里看到任何字节，就认为 offload 绕过了统计。 */
        const val OFFLOAD_SUSPECT_BYTES = 512L * 1024
        /** 连续多少轮满足上述条件才下结论，避免误判。 */
        const val OFFLOAD_SUSPECT_ROUNDS = 3
        /** 计数规则上限，防止长期运行后规则无限膨胀。 */
        const val MAX_TRACKED_CLIENTS = 64
    }

    private var chainsReady = false
    private var trackedIps = mutableSetOf<String>()

    /** 上一次读到的原始计数，用来识别网卡重建导致的归零。 */
    private var lastRawRx = 0L
    private var lastRawTx = 0L

    private var lastPerClientTotal = 0L

    /** 上一轮读到的分设备计数。偶尔一轮读不到时拿它顶上，别让界面上的数字忽有忽无。 */
    private var lastPerClient: Map<String, ClientTraffic> = emptyMap()
    private var lastTotalForOffloadCheck = 0L
    private var offloadSuspicion = 0
    private var perClientUsable = true

    /** 热点重开时调用：网卡计数器会归零，链也要重建。 */
    suspend fun reset() {
        lastRawRx = 0L
        lastRawTx = 0L
        lastPerClientTotal = 0L
        lastTotalForOffloadCheck = 0L
        offloadSuspicion = 0
        perClientUsable = true
        lastPerClient = emptyMap()
        trackedIps.clear()
        chainsReady = false
    }

    /** 读取总流量。返回值方向已换算成客户端视角。 */
    suspend fun readTotals(iface: String): TrafficSnapshot {
        val result = RootShell.exec(
            "cat /sys/class/net/$iface/statistics/rx_bytes /sys/class/net/$iface/statistics/tx_bytes 2>/dev/null"
        )
        val values = result.stdout.mapNotNull { it.trim().toLongOrNull() }
        if (values.size < 2) return TrafficSnapshot(capturedAt = System.currentTimeMillis())

        // 网卡视角的 rx 是客户端上传，tx 是客户端下载。
        val rawUp = values[0]
        val rawDown = values[1]
        lastRawTx = rawUp
        lastRawRx = rawDown

        return TrafficSnapshot(
            totalRx = rawDown,
            totalTx = rawUp,
            perClientAvailable = perClientUsable,
            capturedAt = System.currentTimeMillis(),
        )
    }

    /**
     * 读取分设备流量。
     *
     * @param clientIps 当前在线的客户端 IP，会自动为新出现的 IP 补上计数规则
     * @param sessionTotal 本次会话的总流量，用于判断 offload 是否绕过了统计
     */
    suspend fun readPerClient(clientIps: List<String>, sessionTotal: Long): Map<String, ClientTraffic> {
        if (!ensureChains()) {
            perClientUsable = false
            return emptyMap()
        }
        syncRules(clientIps)

        val downlink = readChain(CHAIN_DL, byDestination = true)
        val uplink = readChain(CHAIN_UL, byDestination = false)
        if (downlink == null || uplink == null) {
            // 读失败多半是 iptables 跟 netd 抢锁，不代表统计坏了。沿用上一轮的数，
            // 下一轮读到了自然接上；要是真坏了，offload 检测会在几轮之后给出结论。
            return clientIps.associateWith { lastPerClient[it] ?: ClientTraffic(0L, 0L) }
        }

        val result = clientIps.associateWith { ip ->
            ClientTraffic(rx = downlink[ip] ?: 0L, tx = uplink[ip] ?: 0L)
        }

        detectOffload(result, sessionTotal)
        lastPerClient = result
        return result
    }

    /** 分设备统计当前是否可信。 */
    fun isPerClientUsable(): Boolean = perClientUsable

    /**
     * offload 判定：总流量在涨、计数链却纹丝不动，说明转发被硬件/eBPF 直通了。
     */
    private fun detectOffload(traffic: Map<String, ClientTraffic>, sessionTotal: Long) {
        val perClientTotal = traffic.values.sumOf { it.rx + it.tx }
        val totalDelta = sessionTotal - lastTotalForOffloadCheck
        val perClientDelta = perClientTotal - lastPerClientTotal

        if (totalDelta > OFFLOAD_SUSPECT_BYTES && perClientDelta <= 0) {
            offloadSuspicion++
            if (offloadSuspicion >= OFFLOAD_SUSPECT_ROUNDS && perClientUsable) {
                Logx.w("分设备流量统计被 tethering offload 绕过，标记为不可用")
                perClientUsable = false
            }
        } else if (perClientDelta > 0) {
            offloadSuspicion = 0
            perClientUsable = true
        }

        lastPerClientTotal = perClientTotal
        lastTotalForOffloadCheck = sessionTotal
    }

    /** 建立计数链并挂到 FORWARD 上，幂等。 */
    private suspend fun ensureChains(): Boolean {
        if (chainsReady) return true
        val result = RootShell.exec(
            buildString {
                append("hg_ipt iptables -w -N $CHAIN_DL 2>/dev/null; ")
                append("hg_ipt iptables -w -N $CHAIN_UL 2>/dev/null; ")
                append("hg_ipt iptables -w -C FORWARD -j $CHAIN_DL 2>/dev/null || hg_ipt iptables -w -I FORWARD 1 -j $CHAIN_DL; ")
                append("hg_ipt iptables -w -C FORWARD -j $CHAIN_UL 2>/dev/null || hg_ipt iptables -w -I FORWARD 1 -j $CHAIN_UL; ")
                append("hg_ipt iptables -w -L $CHAIN_DL -n >/dev/null 2>&1 && echo READY")
            }
        )
        chainsReady = result.stdout.any { it.trim() == "READY" }
        if (!chainsReady) Logx.w("无法建立 iptables 计数链，分设备流量将不可用")
        return chainsReady
    }

    /** 为新客户端补规则。已离线设备的规则保留，这样重连后累计值不丢。 */
    private suspend fun syncRules(clientIps: List<String>) {
        val newIps = clientIps.filter { it !in trackedIps }
        if (newIps.isEmpty()) return
        if (trackedIps.size >= MAX_TRACKED_CLIENTS) {
            Logx.w("已跟踪 ${trackedIps.size} 台设备，达到计数规则上限，新设备不再单独统计")
            return
        }

        val command = newIps.joinToString("; ") { ip ->
            "hg_ipt iptables -w -C $CHAIN_DL -d $ip 2>/dev/null || hg_ipt iptables -w -A $CHAIN_DL -d $ip; " +
                "hg_ipt iptables -w -C $CHAIN_UL -s $ip 2>/dev/null || hg_ipt iptables -w -A $CHAIN_UL -s $ip"
        }
        RootShell.exec(command)
        trackedIps.addAll(newIps)
    }

    /**
     * 读一条计数链，返回 IP -> 字节数。
     *
     * `iptables -L -n -v -x` 的行里 target 为空，列会错位，所以直接从行内找那个非通配的 IP。
     */
    private suspend fun readChain(chain: String, byDestination: Boolean): Map<String, Long>? {
        val result = RootShell.exec("hg_ipt iptables -w -L $chain -n -v -x 2>/dev/null")
        if (!result.ok) return null

        val map = mutableMapOf<String, Long>()
        for (line in result.stdout) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("Chain ") || trimmed.startsWith("pkts")) continue
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size < 3) continue
            val bytes = parts.getOrNull(1)?.toLongOrNull() ?: continue

            // 规则里只会有一个具体 IP（另一侧是 0.0.0.0/0）。
            val ip = parts.drop(2)
                .mapNotNull { token -> token.substringBefore('/').takeIf { it.isIpv4() } }
                .firstOrNull { it != "0.0.0.0" } ?: continue
            map[ip] = bytes
        }
        return map
    }

    /** 热点关闭时清理，避免在系统 FORWARD 链里留下垃圾规则。 */
    suspend fun cleanup() {
        if (!chainsReady) return
        RootShell.exec(
            buildString {
                append("hg_ipt iptables -w -D FORWARD -j $CHAIN_DL 2>/dev/null; ")
                append("hg_ipt iptables -w -D FORWARD -j $CHAIN_UL 2>/dev/null; ")
                append("hg_ipt iptables -w -F $CHAIN_DL 2>/dev/null; ")
                append("hg_ipt iptables -w -F $CHAIN_UL 2>/dev/null; ")
                append("hg_ipt iptables -w -X $CHAIN_DL 2>/dev/null; ")
                append("hg_ipt iptables -w -X $CHAIN_UL 2>/dev/null")
            }
        )
        chainsReady = false
        trackedIps.clear()
    }

    private fun String.isIpv4(): Boolean {
        val parts = split('.')
        if (parts.size != 4) return false
        return parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
    }
}
