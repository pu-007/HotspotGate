package com.hotspotgate.app.web

import android.content.Context
import com.hotspotgate.app.core.Ipv4Network
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.data.Band
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.data.SecurityType
import com.hotspotgate.app.hotspot.ChartRange
import com.hotspotgate.app.hotspot.DhcpReservationClient
import com.hotspotgate.app.hotspot.HotspotActionResult
import com.hotspotgate.app.hotspot.HotspotManager
import com.hotspotgate.app.sim.NetworkPreference
import com.hotspotgate.app.sim.SimActionResult
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 局域网后台。
 *
 * 只绑定在热点网卡的 IP 上（[hostname]），因此不会监听移动数据或其它网络（需求 F-45）。
 * 前端是 web/ 子工程用 Vite 构建出来的产物，打包进 assets/web/。
 */
class WebServer(
    private val context: Context,
    private val hostname: String,
    prefixLength: Int,
    port: Int,
) : NanoHTTPD(hostname, port) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sse = SseStream(scope)
    private val sessions = SessionStore()

    /** 热点网段，用于拒绝来自其它网络的请求。 */
    private val network: Ipv4Network? = Ipv4Network.of(hostname, prefixLength)

    /** 静态资源读一次就缓存：apk 里的东西进程活着就不会变，没必要每个请求都解压一遍。 */
    private val assetCache = ConcurrentHashMap<String, StaticAsset>()

    private class StaticAsset(val bytes: ByteArray?, val gzipped: ByteArray?)

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.substringBefore('?')

        if (!isAllowed(session)) {
            Logx.w("拒绝来自热点网段外的请求: ${session.remoteIpAddress} $uri")
            return newFixedLengthResponse(
                Response.Status.FORBIDDEN,
                MIME_PLAINTEXT,
                "HotspotGate 只接受来自本热点的访问",
            )
        }

        if (!isKnownHost(session)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "未知的 Host")
        }

        // 顺手用 User-Agent 认一下设备类型——这是所有识别手段里最准的一种
        recordUserAgent(session)

        return runCatching {
            when {
                // 登录接口本身不能要求登录，否则谁也进不来
                uri == "/api/auth/session" -> authStateResponse()
                uri == "/api/auth/login" -> handleLogin(session)
                uri == "/api/auth/logout" -> handleLogout(session)

                // 其余接口一律过闸。静态资源放行——前端要先加载出来才能画登录页，
                // 而它本身不含任何数据，真正的数据都在 /api 后面。
                uri.startsWith("/api/") && !isAuthorized(session) -> unauthorizedResponse()

                uri == "/api/state" -> jsonResponse(StateJson.encode(HotspotManager.snapshot()))
                uri == "/api/dhcp/status" -> dhcpStatusResponse()
                uri == "/api/stream" -> streamResponse()
                uri == "/api/qr.png" -> qrResponse()
                uri == "/api/traffic/history" -> historyResponse(session)
                uri == "/api/traffic/usage" -> usageResponse(session)
                uri == "/api/devices" -> devicesResponse()
                uri.startsWith("/api/devices/") -> handleDeviceAction(session, uri)
                uri.startsWith("/api/sim/") -> handleSimAction(session, uri)
                uri.startsWith("/api/hotspot/") -> handleHotspotAction(session, uri)
                uri == "/api/settings" -> handleSettings(session)
                uri == "/api/access/domain" -> handleDomain(session)
                uri.startsWith("/api/") -> jsonResponse(StateJson.error("未知接口"), Response.Status.NOT_FOUND)
                else -> serveStatic(session, uri)
            }
        }.getOrElse { error ->
            Logx.e("Web 请求处理失败: $uri", error)
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                MIME_PLAINTEXT,
                "服务器内部错误",
            )
        }
    }

    /**
     * NanoHTTPD 默认会把 text 和 json 响应动态 gzip。
     *
     * 两种情况要关掉：SSE 推送流——GZIPOutputStream 不做同步刷新，帧会被攒在压缩器里不发出去，
     * 页面就会以为推送断了退回轮询；已经预压缩好的静态资源——再压一遍是白费电。
     */
    override fun useGzipWhenAccepted(r: Response): Boolean {
        val mime = r.mimeType?.lowercase() ?: return false
        if (mime.startsWith("text/event-stream")) return false
        if (r.getHeader("Content-Encoding") != null) return false
        return mime.contains("/json")
    }

    /**
     * 这次请求是否已登录。
     *
     * 没开认证就一律放行——用户还没设过密码，把他挡在自己的后台外面毫无道理。
     */
    private fun isAuthorized(session: IHTTPSession): Boolean {
        val credentials = currentCredentials()
        if (!credentials.active) return true
        return sessions.isValid(readSessionToken(session))
    }

    /** 从 Cookie 头里取会话令牌。 */
    private fun readSessionToken(session: IHTTPSession): String? {
        val raw = session.headers["cookie"] ?: return null
        return raw.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$COOKIE_NAME=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() }
    }

    /**
     * 当前凭据。读内存里的状态而不是每个请求去碰一次 DataStore：
     * 凭据改动都经过 HotspotManager.updateWebAuth，它会同步刷新状态里的配置。
     */
    private fun currentCredentials(): WebCredentials {
        val config = HotspotManager.snapshot().config
        return WebCredentials(
            enabled = config.webAuthEnabled,
            username = config.webAuthUsername,
            salt = config.webAuthSalt,
            hash = config.webAuthHash,
        )
    }

    /** 前端用它决定画登录页还是画面板。未登录时**不能**把用户名吐出去。 */
    private fun authStateResponse(): Response {
        val credentials = currentCredentials()
        return jsonResponse(JSONObject().put("required", credentials.active).toString())
    }

    private fun handleLogin(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }

        val credentials = currentCredentials()
        if (!credentials.active) {
            return jsonResponse(StateJson.error("后台没有开启访问控制"), Response.Status.BAD_REQUEST)
        }

        val ip = session.remoteIpAddress ?: "unknown"
        if (sessions.isLockedOut(ip)) {
            val seconds = sessions.lockoutRemainingMs(ip) / 1000
            return jsonResponse(
                StateJson.error("尝试次数过多，请 $seconds 秒后再试"),
                Response.Status.FORBIDDEN,
            )
        }

        val body = readJsonBody(session)
        val username = body?.optStringOrNull("username").orEmpty()
        val password = body?.optString("password").orEmpty()

        // 用户名也走常量时间比较，理由和密码一样
        val userOk = MessageDigest.isEqual(
            username.toByteArray(Charsets.UTF_8),
            credentials.username.toByteArray(Charsets.UTF_8),
        )
        if (!userOk || !WebAuth.verify(password, credentials)) {
            sessions.recordFailure(ip)
            Logx.w("Web 登录失败：$ip")
            // 不区分「用户名错」和「密码错」，那等于白送攻击者一半答案
            return jsonResponse(StateJson.error("用户名或密码不对"), Response.Status.UNAUTHORIZED)
        }

        sessions.recordSuccess(ip)
        val token = sessions.issue()
        Logx.i("Web 登录成功：$ip")
        return jsonResponse(StateJson.ok()).apply {
            // HttpOnly：脚本读不到，XSS 也偷不走
            // SameSite=Strict：别的站点发过来的请求不带这个 Cookie，挡住 CSRF
            addHeader(
                "Set-Cookie",
                "$COOKIE_NAME=$token; Path=/; HttpOnly; SameSite=Strict; Max-Age=$COOKIE_MAX_AGE",
            )
        }
    }

    private fun handleLogout(session: IHTTPSession): Response {
        sessions.revoke(readSessionToken(session))
        return jsonResponse(StateJson.ok()).apply {
            addHeader("Set-Cookie", "$COOKIE_NAME=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0")
        }
    }

    private fun unauthorizedResponse(): Response =
        jsonResponse(StateJson.error("需要登录"), Response.Status.UNAUTHORIZED)

    /** 改了用户名/密码或关掉认证时调用，让所有旧会话立刻作废。 */
    fun revokeAllSessions() = sessions.revokeAll()

    /** 只放行同网段来源，双保险（绑定地址已经限制了一层）。 */
    private fun isAllowed(session: IHTTPSession): Boolean {
        val remote = session.remoteIpAddress ?: return false
        if (remote == "127.0.0.1" || remote == "::1") return true
        val net = network ?: return true
        return net.contains(remote.removePrefix("::ffff:"))
    }

    /**
     * Host 头必须是网关 IP 或固定域名。
     *
     * 挡的是 DNS rebinding：恶意网页把自己的域名临时解析到网关 IP，
     * 就能借着用户的浏览器读写后台。那种请求的 Host 是攻击者的域名，在这里就过不去。
     * 没带 Host 的老式请求放行——rebinding 靠的正是浏览器自动带上的 Host。
     */
    private fun isKnownHost(session: IHTTPSession): Boolean {
        val raw = session.headers["host"]?.trim()?.lowercase() ?: return true
        val host = raw.substringBeforeLast(':').removePrefix("[").removeSuffix("]")
        if (host.isEmpty() || host == hostname) return true
        if (host == "localhost" || host == "127.0.0.1") return true
        val domain = HotspotManager.snapshot().access.domain
        return host == domain || host.endsWith(".$domain")
    }

    private fun recordUserAgent(session: IHTTPSession) {
        if (!HotspotManager.isReady()) return
        val userAgent = session.headers["user-agent"] ?: return
        val remote = session.remoteIpAddress ?: return
        runCatching { HotspotManager.deviceRegistry.submitUserAgent(remote, userAgent) }
    }

    /** 流量时间序列。`range` 支持 1h / 6h / 24h / 7d / 30d。 */
    private fun historyResponse(session: IHTTPSession): Response {
        val range = ChartRange.fromKey(session.parameters["range"]?.firstOrNull())
        val mac = session.parameters["mac"]?.firstOrNull()?.takeIf { it.isNotBlank() }
        val series = runBlocking { HotspotManager.trafficChart(range, mac) }
        return jsonResponse(StateJson.encodeSeries(series))
    }

    /** 各设备用量排行。 */
    private fun usageResponse(session: IHTTPSession): Response {
        val range = ChartRange.fromKey(session.parameters["range"]?.firstOrNull())
        val (usage, profiles) = runBlocking {
            HotspotManager.deviceUsage(range) to HotspotManager.deviceProfiles()
        }
        return jsonResponse(StateJson.encodeUsage(usage, profiles))
    }

    /** 全部设备档案，含离线的。 */
    private fun devicesResponse(): Response {
        val profiles = runBlocking { HotspotManager.allDevices() }
        val online = HotspotManager.snapshot().clients
            .mapNotNull { client -> client.mac?.let { it to client.ip } }
            .toMap()
        return jsonResponse(StateJson.encodeDevices(profiles, online))
    }

    /** 设备改名、打标签、分组、遗忘。路径形如 `/api/devices/<mac>/rename`。 */
    private fun handleDeviceAction(session: IHTTPSession, uri: String): Response {
        val segments = uri.removePrefix("/api/devices/").split('/')
        if (segments.size < 2) return jsonResponse(StateJson.error("路径不完整"), Response.Status.BAD_REQUEST)

        val mac = segments[0].lowercase()
        val action = segments[1]
        if (action == "reservation") {
            return when (session.method) {
                Method.GET -> {
                    val result = runBlocking { HotspotManager.dhcpReservation(mac) }
                    jsonResponse(
                        JSONObject()
                            .put("available", result.available)
                            .put("hookLoaded", result.hookLoaded)
                            .put("ip", result.ip ?: JSONObject.NULL)
                            .put("manual", result.manual)
                            .put("activeIp", result.activeIp ?: JSONObject.NULL)
                            .put("error", result.error ?: JSONObject.NULL)
                            .toString(),
                    )
                }
                Method.POST -> {
                    val body = readJsonBody(session)
                    if (body == null || !body.has("ip")) {
                        return jsonResponse(StateJson.error("缺少 ip 字段"), Response.Status.BAD_REQUEST)
                    }
                    val rawIp = body.opt("ip")
                    val ip = when {
                        rawIp == JSONObject.NULL -> null
                        rawIp is String && rawIp.isNotBlank() -> rawIp.trim()
                        else -> return jsonResponse(StateJson.error("IPv4 地址不能为空"), Response.Status.BAD_REQUEST)
                    }
                    actionResponse(runBlocking { HotspotManager.setDhcpReservation(mac, ip) })
                }
                else -> jsonResponse(StateJson.error("必须使用 GET 或 POST"), Response.Status.METHOD_NOT_ALLOWED)
            }
        }
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }
        val body = readJsonBody(session)

        return when (action) {
            "rename" -> {
                val nickname = body?.optStringOrNull("nickname")
                // 同步等写完：前端收到 ok 后会立刻拉一次状态，异步写会让它读到旧值
                runBlocking { HotspotManager.renameDevice(mac, nickname) }
                jsonResponse(StateJson.ok())
            }

            "tags" -> {
                val array = body?.optJSONArray("tags")
                val tags = buildList {
                    for (i in 0 until (array?.length() ?: 0)) {
                        if (array?.isNull(i) == true) continue
                        array?.optString(i)?.trim()
                            ?.takeIf { it.isNotEmpty() && it != "null" }
                            ?.let(::add)
                    }
                }
                runBlocking { HotspotManager.setDeviceTags(mac, tags) }
                jsonResponse(StateJson.ok())
            }

            "group" -> {
                val group = body?.optStringOrNull("group")
                runBlocking { HotspotManager.setDeviceGroup(mac, group) }
                jsonResponse(StateJson.ok())
            }

            "forget" -> actionResponse(runBlocking { HotspotManager.forgetDevice(mac) })

            else -> jsonResponse(StateJson.error("未知操作"), Response.Status.NOT_FOUND)
        }
    }

    /**
     * SIM 卡管控。路径形如 `/api/sim/<subId>/data`。
     *
     * 这些操作都会真实改变手机的联网状态，所以断网、切数据卡、切制式这几项
     * 一律要求 `confirm=yes`——热点的上游就挂在这上面，误触代价太大。
     */
    private fun handleSimAction(session: IHTTPSession, uri: String): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }

        val segments = uri.removePrefix("/api/sim/").split('/')
        if (segments.size < 2) {
            return jsonResponse(StateJson.error("路径不完整"), Response.Status.BAD_REQUEST)
        }
        val subId = segments[0].toIntOrNull()
            ?: return jsonResponse(StateJson.error("subId 不合法"), Response.Status.BAD_REQUEST)
        val action = segments[1]
        val body = readJsonBody(session)
        val confirmed = session.parameters["confirm"]?.firstOrNull() == "yes"

        fun requireConfirm(): Response? =
            if (confirmed) null
            else jsonResponse(StateJson.error("该操作会改变联网状态，需要确认"), Response.Status.BAD_REQUEST)

        return when (action) {
            "data" -> requireConfirm() ?: run {
                val enabled = body?.optBoolean("enabled", true) ?: true
                simResult(runBlocking { HotspotManager.setSimDataEnabled(subId, enabled) })
            }

            "preference" -> requireConfirm() ?: run {
                val name = body?.optStringOrNull("preference")
                val preference = runCatching { NetworkPreference.valueOf(name.orEmpty()) }.getOrNull()
                    ?: return jsonResponse(StateJson.error("未知的网络偏好"), Response.Status.BAD_REQUEST)

                val slot = HotspotManager.snapshot().sims
                    .firstOrNull { it.subId == subId }?.slotIndex
                    ?: return jsonResponse(StateJson.error("找不到这张卡"), Response.Status.NOT_FOUND)

                simResult(runBlocking { HotspotManager.setSimPreference(subId, slot, preference) })
            }

            "default-data" -> requireConfirm() ?: run {
                simResult(runBlocking { HotspotManager.setDefaultDataSim(subId) })
            }

            "restore" -> requireConfirm() ?: run {
                simResult(runBlocking { HotspotManager.restoreSimData(subId) })
            }

            // 改配额只是写配置，不动联网状态，不需要确认
            "quota" -> {
                runBlocking {
                    HotspotManager.updateSimQuota(
                        subId = subId,
                        enabled = if (body?.has("enabled") == true) body.optBoolean("enabled") else null,
                        limitBytes = if (body?.has("limitBytes") == true) body.optLong("limitBytes") else null,
                        period = body?.optStringOrNull("period")?.let { name ->
                            runCatching { QuotaPeriod.valueOf(name) }.getOrNull()
                        },
                        resetDay = if (body?.has("resetDay") == true) body.optInt("resetDay") else null,
                    )
                }
                jsonResponse(StateJson.ok())
            }

            // 校准已用量。只改数字不动联网状态，界面上已经是「填完再保存」的两步操作
            "usage" -> {
                val bytes = body?.optLong("bytes", -1L) ?: -1L
                if (bytes < 0) {
                    jsonResponse(StateJson.error("bytes 不合法"), Response.Status.BAD_REQUEST)
                } else {
                    runBlocking { HotspotManager.setSimUsage(subId, bytes) }
                    jsonResponse(StateJson.ok())
                }
            }

            "reset" -> requireConfirm() ?: run {
                runBlocking { HotspotManager.resetSimUsage(subId) }
                jsonResponse(StateJson.ok())
            }

            else -> jsonResponse(StateJson.error("未知操作"), Response.Status.NOT_FOUND)
        }
    }

    private fun simResult(result: SimActionResult): Response =
        when (result) {
            is SimActionResult.Success -> jsonResponse(StateJson.ok())
            is SimActionResult.Failure ->
                jsonResponse(StateJson.error(result.reason), Response.Status.INTERNAL_ERROR)
        }

    private fun actionResponse(result: HotspotActionResult): Response =
        when (result) {
            is HotspotActionResult.Success -> jsonResponse(StateJson.ok())
            is HotspotActionResult.Failure ->
                jsonResponse(StateJson.error(result.reason), Response.Status.BAD_REQUEST)
        }

    /**
     * Web 端的热点操作。
     *
     * 关闭是破坏性动作，除了前端弹窗确认外，这里还要求显式带上 `confirm=yes`，
     * 避免被误触发的 GET 请求或预取直接切断服务（F-43 / F-14）。
     */
    private fun handleHotspotAction(session: IHTTPSession, uri: String): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }

        val body = readJsonBody(session)
        val confirmed = session.parameters["confirm"]?.firstOrNull() == "yes"

        return when (uri) {
            "/api/hotspot/disable" -> {
                if (!confirmed) {
                    jsonResponse(StateJson.error("关闭热点需要确认"), Response.Status.BAD_REQUEST)
                } else {
                    scope.launch { HotspotManager.disableHotspot() }
                    jsonResponse(StateJson.ok())
                }
            }

            "/api/hotspot/enable" -> {
                scope.launch { HotspotManager.enableHotspot() }
                jsonResponse(StateJson.ok())
            }

            "/api/hotspot/config" -> updateConfig(body, confirmed)

            "/api/hotspot/restart" -> {
                if (!confirmed) {
                    jsonResponse(StateJson.error("重启热点需要确认"), Response.Status.BAD_REQUEST)
                } else {
                    // 异步执行：重启会掐掉当前这条 HTTP 连接，同步等只会等到超时
                    scope.launch { HotspotManager.restartHotspot() }
                    jsonResponse(StateJson.ok())
                }
            }

            else -> jsonResponse(StateJson.error("未知操作"), Response.Status.NOT_FOUND)
        }
    }

    /**
     * 改热点配置（SSID / 密码 / 频段 / 加密方式）。
     *
     * 只传要改的字段，没传的沿用当前值——密码尤其如此：页面上并不显示当前密码，
     * 留空就是「不动密码」，而不是「把密码清空」。
     *
     * 校验同步做、生效异步做：密码太短这类错误要当场告诉用户，
     * 而真正重启热点会把发起请求的这台设备一起踢下线，同步等只能等到超时。
     */
    private fun updateConfig(body: JSONObject?, confirmed: Boolean): Response {
        if (body == null) {
            return jsonResponse(StateJson.error("请求体不是合法 JSON"), Response.Status.BAD_REQUEST)
        }

        val current = runBlocking { HotspotManager.currentConfig() }
        val band = body.optStringOrNull("band")?.let { value ->
            Band.entries.firstOrNull { it.cmdValue == value }
                ?: return jsonResponse(StateJson.error("未知频段 $value"), Response.Status.BAD_REQUEST)
        } ?: current.band
        val security = body.optStringOrNull("security")?.let { value ->
            SecurityType.entries.firstOrNull { it.name == value }
                ?: return jsonResponse(
                    StateJson.error("未知加密方式 $value"),
                    Response.Status.BAD_REQUEST,
                )
        } ?: current.security

        val next = current.copy(
            // SSID 和密码的「空」含义不同：页面上不显示密码，留空就是不改；
            // 而 SSID 是显示着的，用户清空再提交是想改成空——那是个错误，
            // 得让 validate() 拒绝掉，不能静默当成「不改」还回一句 ok。
            ssid = if (body.has("ssid")) body.optString("ssid").trim() else current.ssid,
            password = body.optStringOrNull("password") ?: current.password,
            band = band,
            security = security,
        )

        next.validate()?.let {
            return jsonResponse(StateJson.error(it), Response.Status.BAD_REQUEST)
        }

        // 改了 SSID / 密码 / 频段 / 加密方式就必须重开热点，否则改动只躺在配置里不生效
        val restart = next.hotspotDiffers(current) && HotspotManager.snapshot().status.enabled

        if (restart && !confirmed) {
            return jsonResponse(
                StateJson.error("这些改动需要重开热点，所有设备会断开重连，请确认"),
                Response.Status.BAD_REQUEST,
            )
        }

        scope.launch { HotspotManager.saveConfig(next, restartHotspot = restart) }
        return jsonResponse(StateJson.ok())
    }

    /**
     * 改运行设置（开机自启、保活、精确流量、刷新间隔）。只传要改的字段，即时生效。
     *
     * 热点参数和登录凭据不在这里：前者要走确认重启的流程，后者只能在手机上改——
     * 不然拿到一个会话就能顺手把管理员锁在门外。
     */
    private fun handleSettings(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }
        val body = readJsonBody(session)
            ?: return jsonResponse(StateJson.error("请求体不是合法 JSON"), Response.Status.BAD_REQUEST)

        val interval = if (body.has("refreshIntervalMs")) {
            body.optLong("refreshIntervalMs").takeIf { it in ALLOWED_INTERVALS }
                ?: return jsonResponse(StateJson.error("刷新间隔只能是 1、2、3、5 或 10 秒"), Response.Status.BAD_REQUEST)
        } else {
            null
        }

        fun JSONObject.flag(key: String): Boolean? = if (has(key)) optBoolean(key) else null

        val result = runBlocking {
            HotspotManager.updateSettings {
                it.copy(
                    autoStartOnBoot = body.flag("autoStartOnBoot") ?: it.autoStartOnBoot,
                    autoEnableHotspot = body.flag("autoEnableHotspot") ?: it.autoEnableHotspot,
                    keepHotspotAlive = body.flag("keepHotspotAlive") ?: it.keepHotspotAlive,
                    preciseClientTraffic = body.flag("preciseClientTraffic") ?: it.preciseClientTraffic,
                    refreshIntervalMs = interval ?: it.refreshIntervalMs,
                )
            }
        }
        return actionResponse(result)
    }

    /** 开关固定域名、换域名。 */
    private fun handleDomain(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }
        val body = readJsonBody(session)
            ?: return jsonResponse(StateJson.error("请求体不是合法 JSON"), Response.Status.BAD_REQUEST)
        val enabled = if (body.has("enabled")) body.optBoolean("enabled") else null
        val domain = body.optStringOrNull("domain")
        return actionResponse(runBlocking { HotspotManager.setLanDomain(enabled, domain) })
    }

    /**
     * 读取 JSON 请求体。
     *
     * 不用 NanoHTTPD 的 `parseBody`：它按 Content-Type 里的 charset 解码，而客户端发
     * `application/json` 时通常不带 charset，NanoHTTPD 就退化成 ASCII，
     * 中文昵称会整段变成乱码。这里直接读原始字节，固定按 UTF-8 解。
     *
     * query 参数不受影响——那部分在解析请求行时就处理好了，不依赖 parseBody。
     */
    private fun readJsonBody(session: IHTTPSession): JSONObject? {
        val length = session.headers["content-length"]?.trim()?.toIntOrNull() ?: return null
        if (length <= 0 || length > MAX_BODY_BYTES) return null

        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = runCatching { session.inputStream.read(buffer, offset, length - offset) }
                .getOrDefault(-1)
            if (read <= 0) break
            offset += read
        }
        if (offset == 0) return null

        val text = String(buffer, 0, offset, Charsets.UTF_8)
        return runCatching { JSONObject(text) }.getOrNull()
    }

    /**
     * 取字符串字段。
     *
     * org.json 的 `optString` 碰上 JSON null 会返回字面量 "null" 而不是 Kotlin null，
     * 直接用会把设备分组设成一个叫「null」的组。
     */
    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
    }

    /** SSE 实时推送。前端用 EventSource 订阅，断线由浏览器自动重连。 */
    private fun streamResponse(): Response {
        val interval = HotspotManager.snapshot().config.refreshIntervalMs
        val body = sse.open(interval)
        return newChunkedResponse(Response.Status.OK, "text/event-stream", body).apply {
            addHeader("Cache-Control", "no-cache")
            addHeader("Connection", "keep-alive")
            // 关掉可能存在的中间层缓冲，否则事件会被攒着不发
            addHeader("X-Accel-Buffering", "no")
        }
    }

    private fun dhcpStatusResponse(): Response {
        val status = runBlocking { DhcpReservationClient.serviceStatus(context) }
        val body = JSONObject()
            .put("checked", status.checked)
            .put("available", status.available)
            .put("hookLoaded", status.hookLoaded)
            .toString()
        return jsonResponse(body)
    }

    private fun qrResponse(): Response {
        val config = HotspotManager.snapshot().config
        val png = QrCode.png(config.toWifiQrPayload(), 640)
            ?: return newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                MIME_PLAINTEXT,
                "二维码生成失败",
            )
        return newFixedLengthResponse(
            Response.Status.OK,
            "image/png",
            ByteArrayInputStream(png),
            png.size.toLong(),
        ).apply { addHeader("Cache-Control", "no-store") }
    }

    /**
     * 从 assets/web/ 提供前端产物，找不到就回落到 index.html（前端是单页应用）。
     *
     * 构建时给文本类资源都预压缩了一份 .gzip，浏览器支持就直接发那份——
     * 后缀不用 .gz：AGP 合并 assets 时会把 x.gz 当成 x 的重复资源，直接打包失败。
     * 主包压完只剩三分之一，热点下首屏能快不少。
     */
    private fun serveStatic(session: IHTTPSession, uri: String): Response {
        val relative = uri.trimStart('/').ifEmpty { "index.html" }
        if (relative.contains("..")) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "路径不合法")
        }

        val acceptsGzip = session.headers["accept-encoding"]?.contains("gzip") == true
        for (path in listOf(relative, "index.html")) {
            val asset = loadAsset(path)
            val bytes = asset.bytes ?: continue
            val gz = asset.gzipped.takeIf { acceptsGzip }
            val payload = gz ?: bytes

            val response = newFixedLengthResponse(
                Response.Status.OK,
                mimeOf(path),
                ByteArrayInputStream(payload),
                payload.size.toLong(),
            )
            if (gz != null) response.addHeader("Content-Encoding", "gzip")
            response.addHeader("Vary", "Accept-Encoding")
            // Vite 产物带内容哈希，可以长缓存；HTML 必须每次拉最新的。
            if (path == "index.html") {
                response.addHeader("Cache-Control", "no-cache")
            } else {
                response.addHeader("Cache-Control", "public, max-age=31536000, immutable")
            }
            return response
        }

        return newFixedLengthResponse(
            Response.Status.NOT_FOUND,
            MIME_PLAINTEXT,
            "页面不存在。请先构建 web/ 前端（见 README）。",
        )
    }

    private fun loadAsset(path: String): StaticAsset = assetCache.getOrPut(path) {
        fun read(name: String): ByteArray? =
            runCatching { context.assets.open("$ASSET_ROOT/$name").use { it.readBytes() } }.getOrNull()
        val bytes = read(path)
        StaticAsset(bytes, if (bytes != null) read("$path.gzip") else null)
    }

    private fun jsonResponse(body: String, status: Response.Status = Response.Status.OK): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun mimeOf(path: String): String = when (path.substringAfterLast('.', "")) {
        "html" -> "text/html; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "webmanifest" -> "application/manifest+json"
        else -> "application/octet-stream"
    }

    private companion object {
        const val ASSET_ROOT = "web"
        /** 请求体上限。这些接口只收几个短字段，给 64KB 绰绰有余。 */
        const val MAX_BODY_BYTES = 64 * 1024
        const val COOKIE_NAME = "hg_session"
        const val COOKIE_MAX_AGE = 7 * 24 * 3600
        val ALLOWED_INTERVALS = setOf(1_000L, 2_000L, 3_000L, 5_000L, 10_000L)
    }
}

/** 端口被占用等启动失败的情形。 */
class WebServerStartException(message: String, cause: Throwable?) : IOException(message, cause)
