package com.hotspotgate.app.lan

import android.os.SystemClock
import com.hotspotgate.app.core.Ipv4Network
import com.hotspotgate.app.core.Logx
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 固定入口这一轮的结论。 */
data class LanAccessStatus(val active: Boolean, val error: String?)

/**
 * 固定域名入口（默认 `gate.lan`）。
 *
 * 为什么需要它：Android 12 起，系统每次开热点都从 10/8、172.16/12、192.168/16 里
 * 随机挑一个 /24，连网关自己的主机位都是随机的（实测 `10.222.39.193`）。
 * 后台地址跟着变，用户就得每次回手机上看一眼。与其跟系统的随机数较劲，
 * 不如让一个好记的名字永远指向当前网关。
 *
 * 由 DNS 小服务（[LanDnsServer]）加两条只认这个域名的防火墙规则（[LanDnsRules]）组成。
 * 由热点采样循环每轮调用 [sync]，跟着热点起落、跟着网关地址变。
 */
class LanDomainService {

    data class Target(
        val iface: String,
        val gateway: String,
        val prefixLength: Int,
        val domain: String,
    )

    private val mutex = Mutex()

    private var target: Target? = null
    private var server: LanDnsServer? = null
    private var port = 0

    private var rulesReady = false
    private var lastVerifyAt = 0L
    private var nextInstallAt = 0L
    private var error: String? = null

    /** 进程刚起来时可能有上一次留下的规则，第一次进来先清一遍。 */
    private var cleanedLeftovers = false

    /**
     * 让实际状态向 [wanted] 靠拢。
     *
     * @param wanted 热点开着且用户开了这个功能时给出目标，否则传 null 拆掉一切
     */
    suspend fun sync(wanted: Target?): LanAccessStatus = mutex.withLock {
        if (wanted == null) {
            if (target != null || server != null || !cleanedLeftovers) teardown()
            cleanedLeftovers = true
            error = null
            return@withLock LanAccessStatus(active = false, error = null)
        }
        cleanedLeftovers = true

        if (wanted != target) {
            // 网卡、网关或域名变了：DNS 服务换个地方绑，规则在 install 里整体重建
            server?.stop()
            server = null
            rulesReady = false
            nextInstallAt = 0L
            target = wanted
        }

        if (!ensureServer(wanted)) {
            return@withLock LanAccessStatus(active = false, error = error)
        }

        val now = SystemClock.elapsedRealtime()
        if (!rulesReady) {
            if (now < nextInstallAt) return@withLock LanAccessStatus(false, error)
            val outcome = LanDnsRules.install(wanted.iface, wanted.domain, port)
            lastVerifyAt = now
            rulesReady = outcome.ipv4 == LanDnsRules.Check.OK
            if (rulesReady) {
                error = null
                Logx.i("固定域名 ${wanted.domain} → ${wanted.gateway} 已生效（IPv6 拒绝规则：${outcome.ipv6}）")
            } else {
                error = "拦截规则没装上，稍后自动重试"
                nextInstallAt = now + INSTALL_RETRY_MS
            }
        } else if (now - lastVerifyAt >= VERIFY_INTERVAL_MS) {
            lastVerifyAt = now
            when (LanDnsRules.verify(wanted.iface, wanted.domain, port).ipv4) {
                LanDnsRules.Check.OK -> Unit
                LanDnsRules.Check.MISSING -> {
                    Logx.w("固定域名的拦截规则被冲掉了，重新安装")
                    rulesReady = false
                    nextInstallAt = 0L
                }
                // 读失败说明不了规则在不在，过一会儿再看，别为此拆了重装
                LanDnsRules.Check.UNKNOWN -> lastVerifyAt = now - VERIFY_INTERVAL_MS + UNKNOWN_RECHECK_MS
            }
        }

        LanAccessStatus(active = rulesReady && server?.isRunning == true, error = error)
    }

    /** 服务停止时调用：规则和 DNS 服务一起撤掉，不给系统留尾巴。 */
    suspend fun shutdown() = mutex.withLock { teardown() }

    private fun ensureServer(wanted: Target): Boolean {
        if (server?.isRunning == true) return true
        server?.stop()
        server = null

        val network = Ipv4Network.of(wanted.gateway, wanted.prefixLength) ?: run {
            error = "网关地址不合法：${wanted.gateway}"
            return false
        }
        val domain = wanted.domain
        val resolve: (String) -> String? = { name ->
            if (name == domain || name.endsWith(".$domain")) wanted.gateway else null
        }

        for (candidate in PORT_BASE until PORT_BASE + PORT_ATTEMPTS) {
            val instance = LanDnsServer(wanted.gateway, candidate, network, resolve)
            if (instance.start()) {
                if (candidate != port) rulesReady = false // 端口换了，规则里的目标端口也得换
                port = candidate
                server = instance
                return true
            }
        }
        error = "DNS 服务起不来：$PORT_BASE–${PORT_BASE + PORT_ATTEMPTS - 1} 端口都被占用了"
        return false
    }

    private suspend fun teardown() {
        server?.stop()
        server = null
        runCatching { LanDnsRules.remove() }.onFailure { Logx.w("清理固定域名规则失败", it) }
        target = null
        rulesReady = false
    }

    private companion object {
        const val PORT_BASE = 15353
        const val PORT_ATTEMPTS = 5
        /** 规则装失败后隔多久再试。iptables 抢锁失败通常下一轮就好了。 */
        const val INSTALL_RETRY_MS = 10_000L
        /** 多久回读确认一次规则还在。 */
        const val VERIFY_INTERVAL_MS = 30_000L
        /** 回读失败（抢锁）后多久再读一次。 */
        const val UNKNOWN_RECHECK_MS = 5_000L
    }
}
