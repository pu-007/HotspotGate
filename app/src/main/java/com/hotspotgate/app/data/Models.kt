package com.hotspotgate.app.data

import android.os.SystemClock

/** 热点安全类型。取值直接对应 `cmd wifi start-softap` 的安全参数。 */
enum class SecurityType(val cmdValue: String, val label: String, val qrAuth: String) {
    WPA2("wpa2", "WPA2", "WPA"),
    WPA3_TRANSITION("wpa3_transition", "WPA2/WPA3 混合", "WPA"),
    WPA3("wpa3", "WPA3", "SAE"),
    OPEN("open", "开放（无密码）", "nopass");

    val needsPassword: Boolean get() = this != OPEN
}

/** 热点频段。 */
enum class Band(val cmdValue: String, val label: String) {
    BAND_5G("5", "5 GHz（更快，默认）"),
    BAND_2G("2", "2.4 GHz（穿墙和兼容性更好）"),
    ANY("any", "自动");
}

/** 流量配额的统计周期。 */
enum class QuotaPeriod(val label: String) {
    /** 每月固定一天重置，对应运营商账单日。 */
    MONTHLY("每月账单日重置"),
    /** 从上次重置起固定天数滚动。 */
    ROLLING_30D("每 30 天滚动"),
    /** 只能手动重置。 */
    MANUAL("仅手动重置"),
}

/** 用户可配置项，持久化在 DataStore 中。 */
data class HotspotConfig(
    val ssid: String = "HotspotGate",
    /**
     * 热点密码。
     *
     * 默认值是**空**，由 [SettingsRepository] 在首次读取时随机生成一个并落库。
     * 不在这里写一个固定的默认密码：那个值会随代码公开，
     * 等于每一台装了这个应用、又没改过密码的手机，密码都是人尽皆知的。
     */
    val password: String = "",
    val security: SecurityType = SecurityType.WPA2,
    val band: Band = Band.BAND_5G,
    val autoStartOnBoot: Boolean = true,
    val autoEnableHotspot: Boolean = true,
    val keepHotspotAlive: Boolean = true,
    /**
     * 关闭系统的 tethering 硬件加速，换取准确的分设备流量。
     * 代价是转发全部走软件路径，高速下载时更费电、吞吐略降，所以默认关闭。
     */
    val preciseClientTraffic: Boolean = false,
    val webPort: Int = 8080,
    val refreshIntervalMs: Long = 3_000L,

    /**
     * Web 后台的登录凭据。
     *
     * 默认关着：一上来就要密码、而用户还没设过，人就被自己的后台锁在外面了。
     * 但关着确实不安全——连上热点的人都能改 SSID——所以两端都会显眼地提示这件事。
     */
    val webAuthEnabled: Boolean = false,
    val webAuthUsername: String = "admin",
    /** Base64 的盐与 PBKDF2 派生值。明文密码不落库。 */
    val webAuthSalt: String = "",
    val webAuthHash: String = "",

    /**
     * 流量配额。
     *
     * 统计口径是**经热点转发的总量**（AP 网卡上下行之和），也就是别人通过这台手机
     * 用掉的量。达到上限后关闭移动数据，热点本身不会断，已连的设备仍在局域网里。
     */
    val quotaEnabled: Boolean = false,
    val quotaLimitBytes: Long = 80L * 1024 * 1024 * 1024,
    val quotaPeriod: QuotaPeriod = QuotaPeriod.MONTHLY,
    /** 自然月周期的重置日（1–28，避开月末不存在的日期）。 */
    val quotaResetDay: Int = 1,
    /** 上次已知的 AP 网卡名，冷启动时用来跳过一次昂贵的 dumpsys 探测。 */
    val lastApInterface: String = "",
    /**
     * 用户期望热点处于开启状态。
     * 保活逻辑只在这个值为 true 时才自动重开——用户主动关掉的热点不能被自己拉起来。
     */
    val desiredHotspotOn: Boolean = true,
) {
    /** 按 Wi-Fi QR 标准生成二维码内容。 */
    fun toWifiQrPayload(): String {
        val auth = security.qrAuth
        val s = escapeQr(ssid)
        val p = if (security.needsPassword) escapeQr(password) else ""
        return "WIFI:T:$auth;S:$s;P:$p;H:false;;"
    }

    private fun escapeQr(value: String): String =
        value.replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:")
            .replace("\"", "\\\"")

    /** 校验配置是否可用于开启热点，返回不可用的原因。 */
    fun validate(): String? = when {
        ssid.isBlank() -> "SSID 不能为空"
        ssid.toByteArray(Charsets.UTF_8).size > 32 -> "SSID 超过 32 字节"
        security.needsPassword && password.length < 8 -> "密码至少 8 位"
        security.needsPassword && password.length > 63 -> "密码不能超过 63 位"
        webPort !in 1024..65535 -> "Web 端口需在 1024–65535 之间"
        else -> null
    }
}

/** 热点当前状态。 */
data class HotspotStatus(
    val enabled: Boolean = false,
    val ssid: String? = null,
    val gatewayIpv4: String? = null,
    val interfaceName: String? = null,
    val clientCount: Int = 0,
    val rootAvailable: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    /**
     * 前台服务的启动时刻，取 [SystemClock.elapsedRealtime] 的基准。
     *
     * 不用墙钟：系统时钟被网络校正时会凭空跳几秒甚至几小时，运行时长跟着跳就成了笑话。
     */
    val serviceStartedElapsed: Long = 0L,
) {
    fun webUrl(port: Int): String? = gatewayIpv4?.let { "http://$it:$port" }

    /**
     * 服务已经**连续**运行的毫秒数。
     *
     * 做成计算属性而不是每轮刷新写进去的快照：状态几秒才刷一次，
     * 存快照的话界面上的秒数就会卡着三秒跳一格。这里读一次算一次，永远是新鲜的。
     * 进程被杀重建后从零开始——那正是「连续」二字的含义。
     */
    val uptimeMs: Long
        get() = if (serviceStartedElapsed <= 0) 0L
        else SystemClock.elapsedRealtime() - serviceStartedElapsed
}

/**
 * 一台连入热点的设备。
 *
 * 流量方向以**客户端**为主体：[rxBytes] 是客户端下载（手机发给它的），
 * [txBytes] 是客户端上传（它发给手机的）。
 */
data class ClientDevice(
    val id: String,
    val name: String? = null,
    val ip: String,
    val mac: String? = null,
    val firstSeenAt: Long = 0L,
    val lastSeenAt: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    /** 实时速率，字节/秒。 */
    val rxRate: Long = 0L,
    val txRate: Long = 0L,
    val trafficAvailable: Boolean = false,
    val online: Boolean = true,

    /** 以下几项来自设备档案，由 DeviceRegistry 填充。 */
    val kind: com.hotspotgate.app.data.db.DeviceKind = com.hotspotgate.app.data.db.DeviceKind.UNKNOWN,
    val kindEvidence: String? = null,
    val modelIdentifier: String? = null,
    val tags: List<String> = emptyList(),
    val groupName: String? = null,
    /** 跨会话累计用量，区别于本次会话的 [rxBytes]/[txBytes]。 */
    val lifetimeRxBytes: Long = 0L,
    val lifetimeTxBytes: Long = 0L,
) {
    val connectedMillis: Long
        get() = if (firstSeenAt > 0) (if (online) System.currentTimeMillis() else lastSeenAt) - firstSeenAt else 0L
}

/**
 * 一次流量采样。方向语义同 [ClientDevice]。
 *
 * 只保留网卡口径这一套数字：热点一开网卡就是新建的，计数从零起算，
 * 再单独记一份「会话累计」只会得到两个一模一样的值。
 */
data class TrafficSnapshot(
    /** 下行总量：客户端下载的字节数。 */
    val totalRx: Long = 0L,
    /** 上行总量：客户端上传的字节数。 */
    val totalTx: Long = 0L,
    /** 实时下行速率，字节/秒。 */
    val rxRate: Long = 0L,
    /** 实时上行速率，字节/秒。 */
    val txRate: Long = 0L,
    val perClientAvailable: Boolean = false,
    val capturedAt: Long = 0L,
)

/** 服务对外暴露的完整状态，App 与 Web 后台共用同一份。 */
data class GateState(
    val status: HotspotStatus = HotspotStatus(),
    val config: HotspotConfig = HotspotConfig(),
    val clients: List<ClientDevice> = emptyList(),
    val traffic: TrafficSnapshot = TrafficSnapshot(),
    val quota: com.hotspotgate.app.hotspot.QuotaSnapshot? = null,
    /** 每张 SIM 卡的状态：信号、制式、用量、配额。 */
    val sims: List<com.hotspotgate.app.sim.SimCard> = emptyList(),
    val webServerRunning: Boolean = false,
    val webServerError: String? = null,
)
