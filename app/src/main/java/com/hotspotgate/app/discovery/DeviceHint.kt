package com.hotspotgate.app.discovery

import com.hotspotgate.app.data.db.DeviceKind

/**
 * 一条关于某台设备的识别线索。
 *
 * 不同来源给出的可信度差别很大，所以带上 [confidence]，
 * 由上层决定要不要覆盖已有判断。
 */
data class DeviceHint(
    /** 线索来自哪个 IP。MAC 由上层通过 ARP 表关联。 */
    val ip: String,
    val name: String? = null,
    val model: String? = null,
    val kind: DeviceKind = DeviceKind.UNKNOWN,
    val confidence: Int = 0,
    val evidence: String = "",
)

/**
 * 从 mDNS 报文里推断设备身份。
 *
 * Apple 生态在 mDNS 上话很多（`_companion-link`、`_remotepairing`、`_airplay` …），
 * 而且 TXT 里常常直接带机型标识，所以苹果设备识别率很高。
 * Android 和 Windows 基本不广播这些，得靠 DHCP 指纹补（见 DhcpSniffer）。
 */
object MdnsAnalyzer {

    /** Apple 机型标识前缀 → 设备类型。例如 `iPhone14,5`、`MacBookAir10,1`。 */
    private val MODEL_PREFIXES = listOf(
        "iphone" to DeviceKind.IPHONE,
        "ipad" to DeviceKind.IPAD,
        "ipod" to DeviceKind.APPLE_OTHER,
        "macbook" to DeviceKind.MAC,
        "imac" to DeviceKind.MAC,
        "macmini" to DeviceKind.MAC,
        "macpro" to DeviceKind.MAC,
        "macstudio" to DeviceKind.MAC,
        "mac" to DeviceKind.MAC,
        "watch" to DeviceKind.APPLE_OTHER,
        "appletv" to DeviceKind.APPLE_OTHER,
        "audioaccessory" to DeviceKind.APPLE_OTHER,
    )

    /** 出现在设备名/主机名里的关键词。顺序有意义，长的先匹配。 */
    private val NAME_KEYWORDS = listOf(
        "iphone" to DeviceKind.IPHONE,
        "ipad" to DeviceKind.IPAD,
        "macbook" to DeviceKind.MAC,
        "imac" to DeviceKind.MAC,
        "mac-mini" to DeviceKind.MAC,
        "macmini" to DeviceKind.MAC,
        "mac-studio" to DeviceKind.MAC,
        "mac-pro" to DeviceKind.MAC,
        "-mac" to DeviceKind.MAC,
        "的mac" to DeviceKind.MAC,
        "android" to DeviceKind.ANDROID,
        "redmi" to DeviceKind.ANDROID,
        "xiaomi" to DeviceKind.ANDROID,
        "huawei" to DeviceKind.ANDROID,
        "honor" to DeviceKind.ANDROID,
        "oneplus" to DeviceKind.ANDROID,
        "oppo" to DeviceKind.ANDROID,
        "vivo" to DeviceKind.ANDROID,
        "samsung" to DeviceKind.ANDROID,
        "galaxy" to DeviceKind.ANDROID,
        "pixel" to DeviceKind.ANDROID,
        // Windows 默认主机名就是 DESKTOP-XXXXXXX / LAPTOP-XXXXXXX
        "desktop-" to DeviceKind.WINDOWS,
        "laptop-" to DeviceKind.WINDOWS,
        "windows" to DeviceKind.WINDOWS,
    )

    /** 服务类型 → (设备类型, 置信度)。只列能推断出东西的。 */
    private val SERVICE_SIGNALS = listOf(
        // iOS 17+ 才有，Mac 上基本见不到
        "_remotepairing._tcp" to (DeviceKind.IPHONE to 60),
        "_apple-mobdev2._tcp" to (DeviceKind.IPHONE to 60),
        // Mac 特有：唤醒代理由 Mac 或 Apple TV 提供
        "_sleep-proxy._udp" to (DeviceKind.MAC to 45),
        // 整个 Apple 生态通用，只能说明是苹果设备
        "_companion-link._tcp" to (DeviceKind.APPLE_OTHER to 40),
        "_airplay._tcp" to (DeviceKind.APPLE_OTHER to 35),
        "_raop._tcp" to (DeviceKind.APPLE_OTHER to 35),
        // Linux 的 avahi 默认广播
        "_workstation._tcp" to (DeviceKind.LINUX to 30),
    )

    /**
     * 从一个 mDNS 报文里提取线索。
     *
     * ⚠️ 这里有个很容易踩的坑：**报文里的名字不一定是发送者自己的名字**。
     * 设备查询别人的服务时，问题段里写的是**对方**的名字——iPhone 找
     * `小明的MacBook Air._companion-link._tcp.local` 时，那串是 Mac 的名字。
     * 拿它给 iPhone 命名，两台设备就会显示成同一个名字。
     *
     * 所以命名只认「设备自报家门」的部分：先用 A 记录里 rdata 等于来源 IP 的那条
     * 锁定这台设备的主机名，再取指向该主机名的 SRV 记录的实例名。拿不到就不取名，
     * 宁可显示占位名，也不能张冠李戴。
     */
    fun analyze(sourceIp: String, message: MdnsMessage): DeviceHint? {
        // 这台设备自己的主机名：A 记录解析到来源 IP 的那些
        val ownHostnames = message.records
            .filterIsInstance<DnsRecord.A>()
            .filter { it.address == sourceIp }
            .map { it.name }
            .toSet()

        // 指向自己主机名的服务实例名，通常比主机名更好看（含空格和中文）
        val ownInstances = message.records
            .filterIsInstance<DnsRecord.Srv>()
            .filter { it.target in ownHostnames }
            .map { it.name }

        val name = ownInstances.firstNotNullOfOrNull { friendlyName(it) }
            ?: ownHostnames.firstNotNullOfOrNull { friendlyName(it) }

        var best = DeviceHint(ip = sourceIp)
        var model: String? = null

        // 1) TXT 里的机型标识最准。只认属于自己实例的那条，别人的 TXT 不算数
        message.records.filterIsInstance<DnsRecord.Txt>()
            .filter { ownInstances.isEmpty() || it.name in ownInstances }
            .forEach { txt ->
                val rawModel = txt.entries["model"] ?: txt.entries["rpMd"] ?: txt.entries["am"]
                if (!rawModel.isNullOrBlank()) {
                    model = rawModel
                    kindFromModel(rawModel)?.let { kind ->
                        if (95 > best.confidence) {
                            best = best.copy(
                                kind = kind,
                                confidence = 95,
                                evidence = "mDNS 机型 $rawModel",
                            )
                        }
                    }
                }
            }

        // 2) 服务类型。自己宣告（记录段）＝我提供这个服务，可信；
        //    查询段只说明「我在找这个服务」，信号弱得多，权重砍到四成
        val announced = message.records.map { it.name.lowercase() }
        val asked = message.questions.map { it.lowercase() }

        SERVICE_SIGNALS.forEach { (service, signal) ->
            val (kind, confidence) = signal
            val fromRecord = announced.any { it.contains(service) }
            val fromQuestion = asked.any { it.contains(service) }
            val score = when {
                fromRecord -> confidence
                fromQuestion -> confidence * 4 / 10
                else -> 0
            }
            if (score > best.confidence) {
                best = best.copy(
                    kind = kind,
                    confidence = score,
                    evidence = if (fromRecord) "mDNS 服务 $service" else "mDNS 查询 $service",
                )
            }
        }

        // 3) 名字里的关键词。只看已经确认属于这台设备的名字
        val ownNames = ownHostnames + ownInstances
        for (candidate in ownNames) {
            val lower = candidate.lowercase()
            NAME_KEYWORDS.forEach { (keyword, kind) ->
                if (lower.contains(keyword) && 85 > best.confidence) {
                    best = best.copy(kind = kind, confidence = 85, evidence = "名称包含 $keyword")
                }
            }
        }

        if (best.confidence == 0 && name == null && model == null) return null
        return best.copy(name = name, model = model)
    }

    private fun kindFromModel(model: String): DeviceKind? {
        val lower = model.lowercase()
        return MODEL_PREFIXES.firstOrNull { lower.startsWith(it.first) }?.second
    }

    /**
     * 从 mDNS 名字里还原出人看得懂的设备名。
     *
     * 服务实例名形如 `小明的MacBook Air._companion-link._tcp.local`，
     * 主机名形如 `XiaomingdeMacBook-Air.local`。前者更好看，优先用它。
     */
    private fun friendlyName(raw: String): String? {
        if (raw.isBlank()) return null
        // 服务类型本身（以下划线开头）不是设备名
        if (raw.startsWith("_")) {
            val instance = raw.substringBefore("._")
            if (instance.startsWith("_") || instance.isBlank()) return null
        }

        val instance = raw.substringBefore("._")
        if (instance.isBlank() || instance.startsWith("_")) return null
        if (instance.equals("local", ignoreCase = true)) return null

        // mDNS 会把空格转义成 \032
        val decoded = instance.replace("\\032", " ").replace("\\ ", " ").trim()
            .removeSuffix(".local")
        if (decoded.isEmpty() || decoded.length > 60) return null

        // iOS 17+ 起，_companion-link 之类的服务实例名是一串随机 UUID，
        // 正是为了不暴露真实设备名。把它当成设备名显示出来毫无意义。
        if (UUID_REGEX.matches(decoded)) return null

        // 同理，纯十六进制长串（MAC、随机 ID）也不是给人看的
        if (decoded.length >= 12 && decoded.all { it.isHexOrSeparator() }) return null

        return decoded
    }

    private fun Char.isHexOrSeparator(): Boolean =
        isDigit() || this in 'a'..'f' || this in 'A'..'F' || this == '-' || this == ':'

    private val UUID_REGEX =
        Regex("^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$")
}
