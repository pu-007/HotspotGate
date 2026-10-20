package com.hotspotgate.app.hotspot

import com.hotspotgate.app.core.Ipv4Network
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.data.ClientDevice

/** 一次扫描到的原始邻居条目。 */
private data class Neighbor(val ip: String, val mac: String?, val reachable: Boolean)

/**
 * 通过 ARP / 邻居表发现连入热点的设备。
 *
 * Android 现代 tethering 的 DHCP 服务跑在 NetworkStack 进程内，不落地 lease 文件，
 * 所以拿不到客户端主机名，只能靠 IP + MAC identify。设备名退化成基于 MAC 的短标识。
 */
class ClientTracker {

    /** MAC -> 首次出现时间，用来算连接时长；热点重启时清空。 */
    private val firstSeen = mutableMapOf<String, Long>()

    /** 上一轮的设备快照，用于保留刚离线设备的信息。 */
    private var lastKnown = mapOf<String, ClientDevice>()

    private val neighRegex = Regex("""^(\d+\.\d+\.\d+\.\d+)\s+.*?lladdr\s+([0-9a-fA-F:]{17})\s+(\w+)""")
    private val arpRegex = Regex("""^(\d+\.\d+\.\d+\.\d+)\s+\S+\s+(\S+)\s+([0-9a-fA-F:]{17})\s+\S+\s+(\S+)""")

    /** 热点重开时调用，丢弃所有历史。 */
    fun reset() {
        firstSeen.clear()
        lastKnown = emptyMap()
    }

    /**
     * 扫描当前连接的设备。
     *
     * @param iface AP 网卡名
     * @param gatewayIp 网关自身 IP，需要从结果里排除
     * @param prefixLength 热点网段的前缀长度，网段外的地址一律不认
     */
    suspend fun scan(iface: String, gatewayIp: String, prefixLength: Int): List<ClientDevice> {
        val now = System.currentTimeMillis()
        val neighbors = readNeighbors(iface) + readArpTable(iface)
        val network = Ipv4Network.of(gatewayIp, prefixLength)

        val merged = LinkedHashMap<String, Neighbor>()
        for (entry in neighbors) {
            if (entry.ip == gatewayIp) continue
            // 只认热点网段里的地址。Windows 拿 DHCP 的同时会给自己配一个 169.254 的链路本地地址，
            // 邻居表里同一个 MAC 就挂着两个 IP；两轮各挑中一个的话，按 IP 计的流量会在
            // 「大累计值」和「接近 0」之间来回跳，跳回去那一下就被当成了一大笔新增流量
            if (network != null && !network.contains(entry.ip)) continue
            if (entry.mac == null || entry.mac == "00:00:00:00:00:00") continue
            val existing = merged[entry.mac]
            // 同一 MAC 出现多条时，优先保留可达的那条。
            if (existing == null || (!existing.reachable && entry.reachable)) {
                merged[entry.mac] = entry
            }
        }

        val online = merged.values.map { neighbor ->
            val key = neighbor.mac!!
            val since = firstSeen.getOrPut(key) { lastKnown[key]?.firstSeenAt?.takeIf { it > 0 } ?: now }
            ClientDevice(
                id = key,
                name = displayName(key),
                ip = neighbor.ip,
                mac = key,
                firstSeenAt = since,
                lastSeenAt = now,
                online = true,
            )
        }

        lastKnown = online.associateBy { it.id }
        // 邻居表里已经消失的设备直接不再返回，符合 F-34 的「移出当前列表」。
        firstSeen.keys.retainAll(lastKnown.keys)
        return online.sortedBy { it.ip.toSortKey() }
    }

    /** `ip neigh` 是最实时的来源。 */
    private suspend fun readNeighbors(iface: String): List<Neighbor> {
        val result = RootShell.exec("ip neigh show dev $iface 2>/dev/null")
        if (!result.ok) return emptyList()
        return result.stdout.mapNotNull { line ->
            val match = neighRegex.find(line.trim()) ?: return@mapNotNull null
            val state = match.groupValues[3].uppercase()
            // FAILED / INCOMPLETE 说明对端已经不在了。
            if (state == "FAILED" || state == "INCOMPLETE") return@mapNotNull null
            Neighbor(
                ip = match.groupValues[1],
                mac = match.groupValues[2].lowercase(),
                reachable = state == "REACHABLE" || state == "DELAY" || state == "PROBE",
            )
        }
    }

    /** `/proc/net/arp` 作为补充，某些 ROM 上 neigh 表刷新更慢。 */
    private suspend fun readArpTable(iface: String): List<Neighbor> {
        val result = RootShell.exec("cat /proc/net/arp 2>/dev/null")
        if (!result.ok) return emptyList()
        return result.stdout.drop(1).mapNotNull { line ->
            val match = arpRegex.find(line.trim()) ?: return@mapNotNull null
            if (match.groupValues[4] != iface) return@mapNotNull null
            val flags = match.groupValues[2]
            // 0x0 表示条目不完整。
            if (flags == "0x0") return@mapNotNull null
            Neighbor(
                ip = match.groupValues[1],
                mac = match.groupValues[3].lowercase(),
                reachable = true,
            )
        }
    }

    /** 拿不到主机名时，用 MAC 后半段拼一个稳定可读的名字。 */
    private fun displayName(mac: String): String {
        val tail = mac.replace(":", "").takeLast(4).uppercase()
        return "设备 $tail"
    }

    /** 让 192.168.1.9 排在 192.168.1.10 前面。 */
    private fun String.toSortKey(): Long =
        split('.').fold(0L) { acc, part -> acc * 256 + (part.toLongOrNull() ?: 0L) }
}
