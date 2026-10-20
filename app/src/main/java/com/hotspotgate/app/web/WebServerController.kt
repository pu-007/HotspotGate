package com.hotspotgate.app.web

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.hotspot.HotspotManager
import java.net.BindException

/**
 * 让 Web 服务跟着热点起落：热点开了就在网关 IP 上监听，热点关了就停。
 */
class WebServerController(private val context: Context) {

    private var server: WebServer? = null
    private var boundHost: String? = null
    private var boundPrefix: Int = 0
    private var boundPort: Int = 0

    init {
        StateJson.appVersion = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    /** 根据最新状态决定启动、停止还是重新绑定。 */
    @Synchronized
    fun syncWith(state: GateState) {
        val host = state.status.gatewayIpv4
        val prefix = state.status.prefixLength
        val port = state.config.webPort

        if (!state.status.enabled || host.isNullOrBlank()) {
            stop()
            return
        }

        // 网关 IP 或端口变了就得重新绑定。
        if (server != null && (host != boundHost || prefix != boundPrefix || port != boundPort)) {
            Logx.i("Web 服务绑定变更：$boundHost:$boundPort -> $host:$port")
            stop()
        }

        if (server != null) return
        start(host, prefix, port)
    }

    private fun start(host: String, prefix: Int, port: Int) {
        val instance = WebServer(context, host, prefix, port)
        try {
            instance.start(SOCKET_READ_TIMEOUT_MS, true)
            server = instance
            boundHost = host
            boundPrefix = prefix
            boundPort = port
            HotspotManager.updateWebServerState(running = true, error = null)
            Logx.i("Web 后台已启动: http://$host:$port")
        } catch (e: BindException) {
            instance.stop()
            val message = "端口 $port 已被占用，请在设置里换一个端口"
            Logx.w(message, e)
            HotspotManager.updateWebServerState(running = false, error = message)
        } catch (e: Exception) {
            instance.stop()
            val message = "Web 后台启动失败：${e.message ?: e::class.java.simpleName}"
            Logx.e(message, e)
            HotspotManager.updateWebServerState(running = false, error = message)
        }
    }

    /** 改了用户名/密码或关掉访问控制时调用：让所有已登录的浏览器立刻掉线重登。 */
    @Synchronized
    fun revokeAllSessions() {
        server?.revokeAllSessions()
    }

    @Synchronized
    fun stop() {
        server?.let {
            runCatching { it.stop() }
            Logx.i("Web 后台已停止")
        }
        if (server != null) {
            HotspotManager.updateWebServerState(running = false, error = null)
        }
        server = null
        boundHost = null
        boundPrefix = 0
        boundPort = 0
    }

    private companion object {
        /** 保持连接的读超时，给轮询留够时间但别让死连接占着线程。 */
        const val SOCKET_READ_TIMEOUT_MS = 15_000
    }
}
