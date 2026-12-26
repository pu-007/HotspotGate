package com.hotspotgate.app.hotspot

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.core.SystemBridge
import com.hotspotgate.app.core.BridgeResult
import com.hotspotgate.app.core.shellQuote
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.Band
import com.hotspotgate.app.data.SecurityType

/** AP 网卡的地址信息。 */
data class ApAddress(
    val interfaceName: String,
    val ipv4: String,
    val prefixLength: Int,
) {
    /** 该网段的 CIDR，用于给 iptables 计数规则限定范围。 */
    val cidr: String
        get() {
            val octets = ipv4.split('.').mapNotNull { it.toIntOrNull() }
            if (octets.size != 4) return "$ipv4/$prefixLength"
            val addr = (octets[0] shl 24) or (octets[1] shl 16) or (octets[2] shl 8) or octets[3]
            val mask = if (prefixLength == 0) 0 else (-1 shl (32 - prefixLength))
            val network = addr and mask
            val base = "${(network ushr 24) and 0xFF}.${(network ushr 16) and 0xFF}." +
                "${(network ushr 8) and 0xFF}.${network and 0xFF}"
            return "$base/$prefixLength"
        }
}

/** 开关热点的结果。 */
sealed interface HotspotActionResult {
    data class Success(val interfaceName: String?) : HotspotActionResult
    data class Failure(val reason: String) : HotspotActionResult
}

/**
 * 通过 root 执行 `cmd wifi` 控制系统热点。
 *
 * 之所以不用 `TetheringManager` / `WifiManager` 的隐藏 API：那条路需要签名级权限，
 * 第三方应用拿不到。而 `cmd wifi start-softap` 在 root 下走的是完整 tethering 流程
 * （带 TetheringRequest，因此 DHCP 与 NAT 都由系统负责），正是我们想要的。
 */
object HotspotController {

    private const val START_TIMEOUT_MS = 40_000L
    private const val STOP_TIMEOUT_MS = 20_000L

    /** 从 start-softap 回显里抓 AP 网卡名，例如 `mIface='wlan2'`。 */
    private val IFACE_REGEX = Regex("""mIface='([^']+)'""")
    private val LINK_IFACE_REGEX = Regex("""^\d+:\s*(\S+):.*\bstate\s+(\S+)""")
    private val INET_REGEX = Regex("""inet\s+(\d+\.\d+\.\d+\.\d+)/(\d+)""")
    private val AP_IFACE_REGEX = Regex("""mApInterfaceName:\s*(\S+)""")

    suspend fun isRootAvailable(): Boolean = RootShell.isAvailable()

    /**
     * 开启热点。
     *
     * @param config 使用其中的 SSID / 密码 / 安全类型 / 频段
     */
    suspend fun start(config: HotspotConfig): HotspotActionResult {
        config.validate()?.let { return HotspotActionResult.Failure(it) }

        // MIUI persistent SoftAP settings take precedence over cmd wifi arguments on chopin.
        val security = when (config.security) {
            SecurityType.OPEN -> 0
            SecurityType.WPA2 -> 1
            SecurityType.WPA3 -> 2
        }
        val band = when (config.band) {
            Band.BAND_2G -> 1
            Band.BAND_5G -> 2
            Band.ANY -> 0
        }
        val request = org.json.JSONObject()
            .put("ssid", config.ssid)
            .put("password", if (config.security.needsPassword) config.password else "")
            .put("security", security)
            .put("band", band)
            .toString()
        val applied = SystemBridge.run("wifi-write", request)
        if (applied is BridgeResult.Err) {
            return HotspotActionResult.Failure("MIUI 拒绝应用热点设置: " + applied.reason)
        }

        // 尽量让系统别在空闲时自动关掉热点；即便这里不生效，服务侧的保活轮询也会兜底。
        relaxAutoShutdown()

        val command = buildString {
            append("cmd wifi start-softap ")
            append(config.ssid.shellQuote())
            append(' ')
            append(config.security.cmdValue)
            if (config.security.needsPassword) {
                append(' ')
                append(config.password.shellQuote())
            }
            append(" -b ")
            append(config.band.cmdValue)
            append(" 2>&1")
        }

        val result = RootShell.exec(command, START_TIMEOUT_MS)
        if (result.code == -1) {
            return HotspotActionResult.Failure(
                RootShell.lastFailureReason ?: "无法执行 root 命令，请确认已在 Magisk 中授权"
            )
        }

        val output = result.text
        val iface = IFACE_REGEX.findAll(output).lastOrNull()?.groupValues?.get(1)
            ?.takeIf { it.isNotBlank() && it != "null" }

        return if (output.contains("SAP is enabled successfully") || iface != null) {
            Logx.i("热点已开启，网卡=$iface")
            HotspotActionResult.Success(iface)
        } else {
            HotspotActionResult.Failure(parseFailure(output))
        }
    }

    /** 关闭热点。调用方必须已经做过二次确认。 */
    suspend fun stop(): HotspotActionResult {
        val result = RootShell.exec("cmd wifi stop-softap 2>&1", STOP_TIMEOUT_MS)
        if (result.code == -1) {
            return HotspotActionResult.Failure(
                RootShell.lastFailureReason ?: "无法执行 root 命令"
            )
        }
        val output = result.text
        return if (output.contains("stopped successfully") || result.ok) {
            Logx.i("热点已关闭")
            HotspotActionResult.Success(null)
        } else {
            HotspotActionResult.Failure(parseFailure(output))
        }
    }

    /**
     * 读取 AP 网卡地址。
     *
     * [hint] 是上次已知的网卡名，命中时可以省掉一次昂贵的 dumpsys。
     * 返回 null 表示热点当前没开（或者网卡还没拿到 IP）。
     */
    suspend fun readApAddress(hint: String?): ApAddress? {
        if (!hint.isNullOrBlank()) {
            queryAddress(hint)?.let { return it }
        }
        val discovered = discoverApInterface() ?: return null
        return queryAddress(discovered)
    }

    /** 用 dumpsys 找出系统当前的 AP 网卡名。开销较大，只在缓存失效时调用。 */
    private suspend fun discoverApInterface(): String? {
        val result = RootShell.exec("dumpsys wifi 2>/dev/null | grep -m1 -E 'mApInterfaceName'")
        val name = result.stdout.firstNotNullOfOrNull { line ->
            AP_IFACE_REGEX.find(line)?.groupValues?.get(1)
        }
        return name?.takeIf { it.isNotBlank() && it != "null" }
    }

    private suspend fun queryAddress(iface: String): ApAddress? {
        val result = RootShell.exec(
            "ip -o link show dev $iface 2>/dev/null && ip -o -4 addr show dev $iface 2>/dev/null"
        )
        if (!result.ok) return null
        val lines = result.stdout
        val link = lines.firstNotNullOfOrNull { line ->
            LINK_IFACE_REGEX.find(line)?.takeIf { it.groupValues[1] == iface }
        } ?: return null
        if (link.groupValues[2] != "UP") return null
        val match = lines.firstNotNullOfOrNull { INET_REGEX.find(it) } ?: return null
        val ip = match.groupValues[1]
        val prefix = match.groupValues[2].toIntOrNull() ?: 24
        return ApAddress(iface, ip, prefix)
    }

    /**
     * 关掉系统的热点空闲自动断开。
     *
     * 这个设置项不一定被所有 ROM 采纳，失败也不影响主流程。
     */
    private suspend fun relaxAutoShutdown() {
        runCatching {
            RootShell.exec("settings put global soft_ap_timeout_enabled 0 2>/dev/null")
        }
    }

    /** 从命令回显里挑出对用户有意义的一行错误。 */
    private fun parseFailure(output: String): String {
        val meaningful = output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .lastOrNull { line ->
                line.contains("fail", ignoreCase = true) ||
                    line.contains("error", ignoreCase = true) ||
                    line.contains("Exception", ignoreCase = true) ||
                    line.contains("disabled", ignoreCase = true)
            }
        return meaningful?.take(180) ?: "开启热点失败，请检查 Wi-Fi 是否被其它功能占用后重试"
    }

    /** 供 UI 展示当前使用的安全类型是否需要密码。 */
    fun requiresPassword(security: SecurityType): Boolean = security.needsPassword
}
