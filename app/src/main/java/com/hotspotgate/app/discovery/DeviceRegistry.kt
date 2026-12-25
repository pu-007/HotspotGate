package com.hotspotgate.app.discovery

import android.content.Context
import android.os.SystemClock
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.db.DeviceKind
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.data.db.GateDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * 设备档案的唯一入口。
 *
 * 把三路线索汇到一起：
 * - mDNS：只知道来源 IP，得靠 ARP 表换算成 MAC
 * - DHCP：直接带 MAC，最省事
 * - 用户手动设置的昵称/标签/分组，优先级永远最高
 *
 * 身份统一用 MAC。设备重连后 IP 会变，MAC 不变（同一 SSID 下随机 MAC 是稳定的）。
 */
class DeviceRegistry(
    context: Context,
    private val scope: CoroutineScope,
) {

    private val db = GateDatabase.get(context)
    private val profiles = db.deviceProfiles()

    /** IP → MAC，由每轮客户端扫描刷新。 */
    private val ipToMac = ConcurrentHashMap<String, String>()

    /** 同一台设备的线索可能同时从两个线程进来，串行化避免互相覆盖。 */
    private val writeMutex = Mutex()

    fun observeProfiles(): Flow<List<DeviceProfile>> = profiles.observeAll()

    suspend fun snapshot(): Map<String, DeviceProfile> = profiles.all().associateBy { it.mac }

    private var nextLeaseRead = 0L
    private var clientsByIp = emptyMap<String, String>()
    @Volatile private var leaseNames = emptyMap<String, String>()

    // MIUI 的 NetworkStack 记录 DHCP ACK。按 MAC 和当前地址双重匹配，跳过历史租约。
    private suspend fun refreshLeaseNames(current: Map<String, String>) {
        val now = SystemClock.elapsedRealtime()
        if (current == clientsByIp && now < nextLeaseRead) return
        val result = RootShell.slow.exec(
            "dumpsys network_stack | grep -F '[ap0.DHCP] Transmitting DhcpRequestPacket with lease' | tail -100"
        )
        val names = mutableMapOf<String, String>()
        for (line in result.stdout) {
            val (mac, ip, name) = LEASE.find(line)?.destructured ?: continue
            if (current[ip] != mac.lowercase()) continue
            val host = name.trim().take(63)
            if (host.isNotBlank() && !host.equals("null", true) && host != "*") names[mac.lowercase()] = host
        }
        leaseNames = names
        clientsByIp = current
        nextLeaseRead = now + 30_000
    }

    /** 每轮扫描后调用：刷新 IP↔MAC 映射，并确保每台在线设备都有档案。 */
    suspend fun syncClients(clients: List<ClientDevice>) {
        val now = System.currentTimeMillis()
        val current = clients.mapNotNull { client -> client.mac?.let { client.ip to it } }.toMap()
        ipToMac.keys.retainAll(current.keys)
        ipToMac.putAll(current)
        refreshLeaseNames(current)
        clients.forEach { client ->
            val mac = client.mac ?: return@forEach

            writeMutex.withLock {
                val existing = profiles.find(mac)
                if (existing == null) {
                    val since = client.firstSeenAt.takeIf { it > 0 } ?: now
                    profiles.upsert(
                        DeviceProfile(
                            mac = mac,
                            lastIp = client.ip,
                            firstSeenAt = since,
                            lastSeenAt = now,
                            sessionStartAt = since,
                        )
                    )
                } else {
                    // 上次见到它是不久之前：中间没断过，沿用原来的起点；隔久了就是新的一次连接
                    val continuing = existing.sessionStartAt > 0 && now - existing.lastSeenAt <= SESSION_GAP_MS
                    val sessionStart = if (continuing) existing.sessionStartAt else client.firstSeenAt.takeIf { it > 0 } ?: now
                    profiles.touch(mac, client.ip, now, sessionStart)
                }
                leaseNames[mac]?.let { name ->
                    if (existing?.detectedName != name) profiles.updateDetectedName(mac, name)
                }
            }
        }
    }

    /** mDNS 线索。来源只有 IP，先换成 MAC 才能落库。 */
    fun submitMdns(hint: DeviceHint) {
        val mac = ipToMac[hint.ip] ?: return
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock {
                applyHint(
                    mac = mac,
                    name = hint.name,
                    model = hint.model,
                    kind = hint.kind,
                    confidence = hint.confidence,
                    evidence = hint.evidence,
                )
            }
        }
    }

    /** DHCP 线索，自带 MAC。 */
    fun submitDhcp(hint: DhcpHint) {
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock {
                applyHint(
                    mac = hint.mac,
                    name = hint.hostname,
                    model = null,
                    kind = hint.kind,
                    confidence = hint.confidence,
                    evidence = hint.evidence,
                )
            }
        }
    }

    /**
     * HTTP User-Agent 线索。
     *
     * 设备打开过 Web 后台就能拿到，准确度是所有来源里最高的，
     * 所以给 99 分——除了用户手改的昵称，别的都盖不过它。
     */
    fun submitUserAgent(ip: String, userAgent: String) {
        val mac = ipToMac[ip] ?: return
        val kind = classifyUserAgent(userAgent) ?: return
        scope.launch(Dispatchers.IO) {
            writeMutex.withLock {
                applyHint(
                    mac = mac,
                    name = null,
                    model = null,
                    kind = kind,
                    confidence = 99,
                    evidence = "浏览器 UA",
                )
            }
        }
    }

    private suspend fun applyHint(
        mac: String,
        name: String?,
        model: String?,
        kind: DeviceKind,
        confidence: Int,
        evidence: String,
    ) {
        // 设备可能还没被扫描到，先建档，否则后面的 UPDATE 全落空
        if (profiles.find(mac) == null) {
            val now = System.currentTimeMillis()
            profiles.upsert(DeviceProfile(mac = mac, firstSeenAt = now, lastSeenAt = now))
        }

        if (kind != DeviceKind.UNKNOWN && confidence > 0) {
            profiles.updateKindIfBetter(mac, kind, confidence, evidence, model)
        }
        if (!name.isNullOrBlank() && mac !in leaseNames) {
            profiles.updateDetectedName(mac, name)
        }
    }

    suspend fun rename(mac: String, nickname: String?) {
        profiles.rename(mac, nickname?.trim()?.takeIf { it.isNotEmpty() })
    }

    suspend fun setTags(mac: String, tags: List<String>) {
        val normalized = tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TAGS)
            .joinToString(",")
        profiles.setTags(mac, normalized)
    }

    suspend fun setGroup(mac: String, groupName: String?) {
        profiles.setGroup(mac, groupName?.trim()?.takeIf { it.isNotEmpty() })
    }

    suspend fun groups(): List<String> = profiles.groups().sorted()

    /** 删掉一台设备的档案。只该对离线设备调用，见 HotspotManager.forgetDevice。 */
    suspend fun forget(mac: String) {
        writeMutex.withLock { profiles.delete(mac) }
        ipToMac.entries.removeIf { it.value == mac }
    }

    /** 把本轮统计到的增量累加进设备的历史总量。 */
    suspend fun addUsage(mac: String, rx: Long, tx: Long) {
        if (rx <= 0 && tx <= 0) return
        profiles.addUsage(mac, rx, tx)
    }

    private fun classifyUserAgent(userAgent: String): DeviceKind? {
        val ua = userAgent.lowercase()
        return when {
            ua.contains("iphone") -> DeviceKind.IPHONE
            ua.contains("ipad") -> DeviceKind.IPAD
            // iPadOS 的 Safari 默认伪装成桌面 Mac，靠触点数区分不了，这里保守归到 Mac
            ua.contains("android") -> DeviceKind.ANDROID
            ua.contains("windows") -> DeviceKind.WINDOWS
            ua.contains("mac os x") || ua.contains("macintosh") -> DeviceKind.MAC
            ua.contains("cros") -> DeviceKind.LINUX
            ua.contains("linux") -> DeviceKind.LINUX
            else -> null
        }
    }

    /** 供调试：打印当前已知的 IP↔MAC 映射规模。 */
    fun mappingSize(): Int = ipToMac.size

    init {
        Logx.d("DeviceRegistry 就绪")
    }

    private companion object {
        val LEASE = Regex("""hwAddr: ([\da-fA-F:]{17}), netAddr: ([\d.]+)/\d+,.*hostname:\s*(.*)""")
        const val MAX_TAGS = 8
        /** 超过这么久没见到，就算断开过，下次出现是新的一次连接。 */
        const val SESSION_GAP_MS = 3 * 60_000L
    }
}
