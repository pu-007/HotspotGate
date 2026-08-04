package com.hotspotgate.app.discovery

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell
import com.hotspotgate.app.data.db.DeviceKind
import java.io.File
import kotlin.concurrent.thread

/** DHCP 抓到的线索。这里直接带 MAC，比 mDNS 的「只有 IP」好用。 */
data class DhcpHint(
    val mac: String,
    val hostname: String? = null,
    val kind: DeviceKind = DeviceKind.UNKNOWN,
    val confidence: Int = 0,
    val evidence: String = "",
)

/**
 * 监听 DHCP 交互，从中提取设备指纹。
 *
 * 设备接入时会在 DHCP 请求里自报家门：
 * - Option 60（vendor class）：Android 是 `android-dhcp-16`，Windows 是 `MSFT 5.0`
 * - Option 12（hostname）：设备名，iOS/macOS 一般只发这个
 *
 * 这是识别 Android 和 Windows 的主要手段——它们不像苹果设备那样在 mDNS 上大声宣告自己。
 *
 * 实现上直接让 tcpdump 用 `-v` 把 DHCP 选项解析成文本，省得自己拆 BOOTP 报文；
 * BPF 过滤在内核里做，只有 DHCP 包会送到用户态，常驻开销很小。
 *
 * 注意这里不能复用 RootShell：那是「发命令、等结果」的模式，而 tcpdump 要长期吐流式输出。
 */
class DhcpSniffer(private val onHint: (DhcpHint) -> Unit) {

    private companion object {
        val MAC_REGEX = Regex("""Client-Ethernet-Address\s+([0-9a-fA-F:]{17})""")
        val HOSTNAME_REGEX = Regex("""Hostname Option 12, length \d+: "([^"]*)"""")
        val VENDOR_REGEX = Regex("""Vendor-Class Option 60, length \d+: "([^"]*)"""")
        /** 一次 DHCP 交互的输出跨多行，超过这么多行还没结束就丢弃，防止状态串台。 */
        const val MAX_LINES_PER_PACKET = 60
    }

    @Volatile
    private var running = false
    private var process: Process? = null
    private var boundInterface: String? = null

    @Synchronized
    fun start(interfaceName: String) {
        if (running && boundInterface == interfaceName) return
        stop()

        val suPath = RootShell.suPath
        if (suPath == null) {
            Logx.d("DHCP 嗅探需要 root，当前不可用")
            return
        }
        if (!File("/system/bin/tcpdump").exists() && !File("/system/xbin/tcpdump").exists()) {
            Logx.i("设备上没有 tcpdump，跳过 DHCP 指纹识别")
            return
        }

        boundInterface = interfaceName
        running = true
        thread(name = "dhcp-sniffer", isDaemon = true) { loop(suPath, interfaceName) }
    }

    @Synchronized
    fun stop() {
        running = false
        runCatching { process?.destroyForcibly() }
        process = null
        boundInterface = null
    }

    private fun loop(suPath: String, interfaceName: String) {
        // -l 行缓冲，否则输出会卡在管道缓冲区里迟迟出不来
        val command = "tcpdump -i $interfaceName -n -v -l 'udp port 67 or udp port 68' 2>/dev/null"

        val proc = runCatching {
            ProcessBuilder(suPath, "-c", command).redirectErrorStream(false).start()
        }.getOrElse { error ->
            Logx.w("DHCP 嗅探启动失败", error)
            running = false
            return
        }
        process = proc

        // stderr 必须排空，否则管道写满会把 tcpdump 卡死
        thread(isDaemon = true) {
            runCatching { proc.errorStream.bufferedReader().forEachLine { } }
        }

        Logx.i("DHCP 嗅探已启动（$interfaceName）")

        var mac: String? = null
        var hostname: String? = null
        var vendorClass: String? = null
        var lineCount = 0

        runCatching {
            proc.inputStream.bufferedReader().forEachLine { line ->
                if (!running) return@forEachLine

                // 新报文起始行形如 `16:28:06.741029 IP 0.0.0.0.68 > ...`
                val isNewPacket = line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t")
                if (isNewPacket || ++lineCount > MAX_LINES_PER_PACKET) {
                    emit(mac, hostname, vendorClass)
                    mac = null
                    hostname = null
                    vendorClass = null
                    lineCount = 0
                }

                MAC_REGEX.find(line)?.let { mac = it.groupValues[1].lowercase() }
                HOSTNAME_REGEX.find(line)?.let { hostname = it.groupValues[1].takeIf(String::isNotBlank) }
                VENDOR_REGEX.find(line)?.let { vendorClass = it.groupValues[1].takeIf(String::isNotBlank) }
            }
        }

        emit(mac, hostname, vendorClass)
        Logx.i("DHCP 嗅探已停止")
        running = false
    }

    private fun emit(mac: String?, hostname: String?, vendorClass: String?) {
        if (mac == null) return
        if (hostname == null && vendorClass == null) return

        val fromVendor = vendorClass?.let(::classifyVendor)
        val fromHostname = hostname?.let(::classifyHostname)
        val best = listOfNotNull(fromVendor, fromHostname).maxByOrNull { it.second } ?: (DeviceKind.UNKNOWN to 0)

        onHint(
            DhcpHint(
                mac = mac,
                hostname = hostname,
                kind = best.first,
                confidence = best.second,
                evidence = when {
                    fromVendor != null && best == fromVendor -> "DHCP vendor-class $vendorClass"
                    fromHostname != null -> "DHCP 主机名 $hostname"
                    else -> "DHCP"
                },
            )
        )
    }

    /** Option 60 最可靠：这是设备的 DHCP 客户端实现自报的。 */
    private fun classifyVendor(vendorClass: String): Pair<DeviceKind, Int>? {
        val lower = vendorClass.lowercase()
        return when {
            lower.startsWith("android-dhcp") -> DeviceKind.ANDROID to 95
            lower.startsWith("msft") -> DeviceKind.WINDOWS to 95
            lower.startsWith("dhcpcd") -> DeviceKind.LINUX to 65
            lower.contains("udhcp") -> DeviceKind.LINUX to 55
            else -> null
        }
    }

    private fun classifyHostname(hostname: String): Pair<DeviceKind, Int>? {
        val lower = hostname.lowercase()
        return when {
            lower.contains("iphone") -> DeviceKind.IPHONE to 90
            lower.contains("ipad") -> DeviceKind.IPAD to 90
            lower.contains("macbook") || lower.contains("imac") ||
                lower.contains("mac-mini") || lower.contains("macmini") ||
                lower.endsWith("-mac") -> DeviceKind.MAC to 88
            lower.startsWith("desktop-") || lower.startsWith("laptop-") -> DeviceKind.WINDOWS to 80
            lower.contains("android") -> DeviceKind.ANDROID to 80
            else -> null
        }
    }
}
