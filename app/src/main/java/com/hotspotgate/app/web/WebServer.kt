package com.hotspotgate.app.web

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.QrCode
import com.hotspotgate.app.data.db.Granularity
import com.hotspotgate.app.data.Band
import com.hotspotgate.app.data.SecurityType
import com.hotspotgate.app.hotspot.HotspotManager
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.io.IOException

/**
 * 局域网状态页。
 *
 * 只绑定在热点网卡的 IP 上（[hostname]），因此不会监听移动数据或其它网络（需求 F-45）。
 * 前端是 web/ 子工程用 Vite 构建出来的产物，打包进 assets/web/。
 */
class WebServer(
    private val context: Context,
    private val hostname: String,
    port: Int,
) : NanoHTTPD(hostname, port) {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val sse = SseStream(scope)
    private val sessions = SessionStore()

    /** 热点网段前缀，用于拒绝来自其它网络的请求。 */
    private val allowedPrefix: String = hostname.substringBeforeLast('.', "")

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
                uri == "/api/stream" -> streamResponse()
                uri == "/api/qr.png" -> qrResponse()
                uri == "/api/traffic/history" -> historyResponse(session)
                uri == "/api/traffic/usage" -> usageResponse(session)
                uri.startsWith("/api/devices/") -> handleDeviceAction(session, uri)
                uri.startsWith("/api/sim/") -> handleSimAction(session, uri)
                uri.startsWith("/api/quota/") -> handleQuotaAction(session, uri)
                uri.startsWith("/api/hotspot/") -> handleHotspotAction(session, uri)
                else -> serveStatic(uri)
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

    private fun currentCredentials(): WebCredentials {
        val config = runBlocking { HotspotManager.currentConfig() }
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
        if (allowedPrefix.isEmpty()) return true
        val remote = session.remoteIpAddress ?: return false
        if (remote == "127.0.0.1" || remote == "::1") return true
        return remote.substringBeforeLast('.', "") == allowedPrefix
    }

    private fun recordUserAgent(session: IHTTPSession) {
        if (!HotspotManager.isReady()) return
        val userAgent = session.headers["user-agent"] ?: return
        val remote = session.remoteIpAddress ?: return
        runCatching { HotspotManager.deviceRegistry.submitUserAgent(remote, userAgent) }
    }

    /** 流量时间序列。`range` 支持 1h / 24h / 7d / 30d。 */
    private fun historyResponse(session: IHTTPSession): Response {
        val rangeMs = parseRange(session.parameters["range"]?.firstOrNull())
        val mac = session.parameters["mac"]?.firstOrNull()?.takeIf { it.isNotBlank() }

        val points = runBlocking { HotspotManager.trafficHistory.series(rangeMs, mac) }
        val bucketMs = when {
            rangeMs <= Granularity.RAW.retentionMs -> Granularity.RAW.bucketMs
            rangeMs <= Granularity.MINUTE.retentionMs -> Granularity.MINUTE.bucketMs
            else -> Granularity.HOUR.bucketMs
        }
        return jsonResponse(StateJson.encodeSeries(points, bucketMs))
    }

    /** 各设备用量排行。 */
    private fun usageResponse(session: IHTTPSession): Response {
        val rangeMs = parseRange(session.parameters["range"]?.firstOrNull())
        val (usage, names) = runBlocking {
            val list = HotspotManager.trafficHistory.usageByDevice(rangeMs)
            val profiles = HotspotManager.deviceProfiles()
            list to profiles.mapValues { it.value.displayName }
        }
        return jsonResponse(StateJson.encodeUsage(usage, names))
    }

    private fun parseRange(raw: String?): Long = when (raw) {
        "1h" -> 60 * 60_000L
        "6h" -> 6 * 60 * 60_000L
        "24h" -> 24 * 60 * 60_000L
        "7d" -> 7L * 24 * 60 * 60_000L
        "30d" -> 30L * 24 * 60 * 60_000L
        else -> 60 * 60_000L
    }

    /** 设备改名、打标签、分组。路径形如 `/api/devices/<mac>/rename`。 */
    private fun handleDeviceAction(session: IHTTPSession, uri: String): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }

        val segments = uri.removePrefix("/api/devices/").split('/')
        if (segments.size < 2) return jsonResponse(StateJson.error("路径不完整"), Response.Status.BAD_REQUEST)

        val mac = segments[0].lowercase()
        val action = segments[1]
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
                val result = runBlocking { HotspotManager.setSimDataEnabled(subId, enabled) }
                simResult(result)
            }

            "preference" -> requireConfirm() ?: run {
                val name = body?.optStringOrNull("preference")
                val preference = runCatching {
                    com.hotspotgate.app.sim.NetworkPreference.valueOf(name.orEmpty())
                }.getOrNull()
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
                            runCatching { com.hotspotgate.app.data.QuotaPeriod.valueOf(name) }.getOrNull()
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

    private fun simResult(result: com.hotspotgate.app.sim.SimActionResult): Response =
        when (result) {
            is com.hotspotgate.app.sim.SimActionResult.Success -> jsonResponse(StateJson.ok())
            is com.hotspotgate.app.sim.SimActionResult.Failure ->
                jsonResponse(StateJson.error(result.reason), Response.Status.INTERNAL_ERROR)
        }

    /** 配额操作：重置用量、恢复移动数据。两者都会影响计费，所以都要求确认。 */
    private fun handleQuotaAction(session: IHTTPSession, uri: String): Response {
        if (session.method != Method.POST) {
            return jsonResponse(StateJson.error("必须使用 POST"), Response.Status.METHOD_NOT_ALLOWED)
        }
        readJsonBody(session)
        val confirmed = session.parameters["confirm"]?.firstOrNull() == "yes"
        if (!confirmed) {
            return jsonResponse(StateJson.error("该操作需要确认"), Response.Status.BAD_REQUEST)
        }

        return when (uri) {
            "/api/quota/reset" -> {
                scope.launch { HotspotManager.resetQuota() }
                jsonResponse(StateJson.ok())
            }

            "/api/quota/restore" -> {
                scope.launch { HotspotManager.restoreMobileData() }
                jsonResponse(StateJson.ok())
            }

            else -> jsonResponse(StateJson.error("未知操作"), Response.Status.NOT_FOUND)
        }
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
                    scope.launch {
                        val config = HotspotManager.currentConfig()
                        HotspotManager.saveConfig(config, restartHotspot = true)
                    }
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
        val needsRestart = next.ssid != current.ssid ||
            next.password != current.password ||
            next.band != current.band ||
            next.security != current.security
        val restart = needsRestart && HotspotManager.snapshot().status.enabled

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

    /** 从 assets/web/ 提供前端产物，找不到就回落到 index.html（前端是单页应用）。 */
    private fun serveStatic(uri: String): Response {
        val relative = uri.trimStart('/').ifEmpty { "index.html" }
        val candidates = listOf(relative, "index.html")

        for (path in candidates) {
            val asset = runCatching { context.assets.open("$ASSET_ROOT/$path") }.getOrNull() ?: continue
            val bytes = asset.use { it.readBytes() }
            val response = newFixedLengthResponse(
                Response.Status.OK,
                mimeOf(path),
                ByteArrayInputStream(bytes),
                bytes.size.toLong(),
            )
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
        else -> "application/octet-stream"
    }

    private companion object {
        const val ASSET_ROOT = "web"
        /** 请求体上限。这些接口只收几个短字段，给 64KB 绰绰有余。 */
        const val MAX_BODY_BYTES = 64 * 1024
        const val COOKIE_NAME = "hg_session"
        const val COOKIE_MAX_AGE = 7 * 24 * 3600
    }
}

/** 端口被占用等启动失败的情形。 */
class WebServerStartException(message: String, cause: Throwable?) : IOException(message, cause)
