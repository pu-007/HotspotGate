package com.hotspotgate.app.lan

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell

/**
 * 固定域名需要的两条防火墙规则。
 *
 * **只动问这一个域名的 DNS 包**，靠 iptables 的 string 匹配实现：DNS 报文里域名是按
 * 「长度 + 字符」编码的，`gate.lan` 就是 `04 gate 03 lan 00`，拿这串字节去包里找，
 * 命中的才处理，其余 DNS 查询一个字节都不碰，照常交给系统的 dnsmasq。
 * 子域名（`x.gate.lan`）编码里同样含这一串，顺带也能命中，正好一起回答。
 *
 * - IPv4：REDIRECT 到 App 里的 DNS 小服务；
 * - IPv6：这台机器的内核没编 IPv6 NAT（`CONFIG_IP6_NF_NAT` 未开），转不过来，
 *   于是直接 REJECT。客户端收到「端口不可达」会立刻改问 IPv4 那台 DNS，落到上面那条规则。
 *   不拒的话，走 IPv6 问 DNS 的设备（双栈下很常见）会从 dnsmasq 拿到「查无此名」。
 *
 * 两条规则都只挂在热点网卡上，碰不到移动数据、USB 调试这些接口。
 * 自建链挂一条跳转，清理时整条链一起删，不会在系统链里留下零碎。
 *
 * 所有 iptables 调用都套着 `hg_ipt`（见 RootShell 的 PRELUDE）：这台机器上它偶尔会跟 netd
 * 抢锁失败，直接报 Connection refused。装完一律回读确认，绝不假装成功。
 */
object LanDnsRules {

    private const val CHAIN_V4 = "hg_lan_dns"
    private const val CHAIN_V6 = "hg_lan_dns6"

    /** 回读的三种结论。读失败不等于规则没了，要分开，不然一次抢锁失败就会触发一次没必要的重装。 */
    enum class Check { OK, MISSING, UNKNOWN }

    data class Outcome(val ipv4: Check, val ipv6: Check)

    suspend fun install(iface: String, domain: String, port: Int): Outcome {
        val match = matchSpec(domain)
        val script = buildString {
            appendLine("hg_ipt iptables -w -t nat -N $CHAIN_V4 >/dev/null 2>&1")
            appendLine("hg_ipt iptables -w -t nat -F $CHAIN_V4")
            appendLine("hg_ipt iptables -w -t nat -A $CHAIN_V4 $match -j REDIRECT --to-ports $port")
            appendLine(unhook("iptables -w -t nat", "PREROUTING", CHAIN_V4))
            appendLine("hg_ipt iptables -w -t nat -I PREROUTING 1 -i $iface -j $CHAIN_V4")

            appendLine("hg_ipt ip6tables -w -N $CHAIN_V6 >/dev/null 2>&1")
            appendLine("hg_ipt ip6tables -w -F $CHAIN_V6")
            appendLine("hg_ipt ip6tables -w -A $CHAIN_V6 $match -j REJECT --reject-with icmp6-port-unreachable")
            appendLine(unhook("ip6tables -w", "INPUT", CHAIN_V6))
            appendLine("hg_ipt ip6tables -w -I INPUT 1 -i $iface -j $CHAIN_V6")

            append(verifyScript(iface, domain, port))
        }
        val result = RootShell.exec(script, timeoutMs = 30_000)
        val outcome = parse(result.stdout)
        if (outcome.ipv4 != Check.OK) Logx.w("固定域名的 IPv4 拦截规则没装上：${result.text.take(200)}")
        if (outcome.ipv6 != Check.OK) Logx.w("固定域名的 IPv6 拒绝规则没装上，走 IPv6 问 DNS 的设备可能解析不到")
        return outcome
    }

    /** 回读确认规则还在。netd 在网络切换时偶尔会重排表，被冲掉了就得重装。 */
    suspend fun verify(iface: String, domain: String, port: Int): Outcome =
        parse(RootShell.exec(verifyScript(iface, domain, port), timeoutMs = 20_000).stdout)

    suspend fun remove() {
        RootShell.exec(
            buildString {
                appendLine(unhook("iptables -w -t nat", "PREROUTING", CHAIN_V4))
                appendLine("hg_ipt iptables -w -t nat -F $CHAIN_V4 >/dev/null 2>&1")
                appendLine("hg_ipt iptables -w -t nat -X $CHAIN_V4 >/dev/null 2>&1")
                appendLine(unhook("ip6tables -w", "INPUT", CHAIN_V6))
                appendLine("hg_ipt ip6tables -w -F $CHAIN_V6 >/dev/null 2>&1")
                append("hg_ipt ip6tables -w -X $CHAIN_V6 >/dev/null 2>&1; true")
            },
            timeoutMs = 20_000,
        )
    }

    /** `gate.lan` → `|0467617465036c616e00|`，全用十六进制，免得字符本身在 shell 里出岔子。 */
    fun hexPattern(domain: String): String = buildString {
        append('|')
        domain.split('.').forEach { label ->
            append("%02x".format(label.length))
            label.toByteArray(Charsets.US_ASCII).forEach { append("%02x".format(it)) }
        }
        append("00|")
    }

    private fun matchSpec(domain: String): String =
        "-p udp --dport 53 -m string --algo bm --icase --hex-string '${hexPattern(domain)}'"

    /** 删掉所有指向自建链的跳转。网卡可能换过名字，所以按链名找，不按网卡找。 */
    private fun unhook(tool: String, chain: String, target: String): String =
        "hg_ipt $tool -S $chain 2>/dev/null | grep -- '-j $target\$' | sed 's/^-A /-D /' | " +
            "while read -r rule; do hg_ipt $tool \$rule; done"

    /**
     * 用 `-S` + grep 回读而不是 `-C`：string 匹配的规则拿 `-C` 比对不一定可靠，
     * 而 `-S` 打出来的就是规则原文，域名编码和端口一眼对得上。
     *
     * `-S` 本身读失败（抢锁）时输出 UNKNOWN，而不是 MISSING。
     */
    private fun verifyScript(iface: String, domain: String, port: Int): String {
        val pattern = hexPattern(domain)
        return """
            hg_v4_hook=${'$'}(hg_ipt iptables -w -t nat -S PREROUTING); hg_r1=${'$'}?
            hg_v4_rule=${'$'}(hg_ipt iptables -w -t nat -S $CHAIN_V4); hg_r2=${'$'}?
            case "${'$'}hg_v4_hook${'$'}hg_v4_rule" in
              *"Connection refused"*|*"can't initialize"*) echo $MARK_V4_UNKNOWN ;;
              *) if [ ${'$'}hg_r1 -eq 0 ] && [ ${'$'}hg_r2 -eq 0 ] &&
                    echo "${'$'}hg_v4_hook" | grep -q -- '-i $iface -j $CHAIN_V4${'$'}' &&
                    echo "${'$'}hg_v4_rule" | grep -F -- '$pattern' | grep -q -- '--to-ports $port'
                 then echo $MARK_V4_OK; else echo $MARK_V4_MISSING; fi ;;
            esac
            hg_v6_hook=${'$'}(hg_ipt ip6tables -w -S INPUT); hg_r3=${'$'}?
            hg_v6_rule=${'$'}(hg_ipt ip6tables -w -S $CHAIN_V6); hg_r4=${'$'}?
            case "${'$'}hg_v6_hook${'$'}hg_v6_rule" in
              *"Connection refused"*|*"can't initialize"*) echo $MARK_V6_UNKNOWN ;;
              *) if [ ${'$'}hg_r3 -eq 0 ] && [ ${'$'}hg_r4 -eq 0 ] &&
                    echo "${'$'}hg_v6_hook" | grep -q -- '-i $iface -j $CHAIN_V6${'$'}' &&
                    echo "${'$'}hg_v6_rule" | grep -q -F -- '$pattern'
                 then echo $MARK_V6_OK; else echo $MARK_V6_MISSING; fi ;;
            esac
            true
        """.trimIndent()
    }

    private fun parse(lines: List<String>): Outcome {
        val marks = lines.map { it.trim() }.toSet()
        fun pick(ok: String, missing: String) = when {
            ok in marks -> Check.OK
            missing in marks -> Check.MISSING
            else -> Check.UNKNOWN
        }
        return Outcome(
            ipv4 = pick(MARK_V4_OK, MARK_V4_MISSING),
            ipv6 = pick(MARK_V6_OK, MARK_V6_MISSING),
        )
    }

    private const val MARK_V4_OK = "HG_V4_OK"
    private const val MARK_V4_MISSING = "HG_V4_MISSING"
    private const val MARK_V4_UNKNOWN = "HG_V4_UNKNOWN"
    private const val MARK_V6_OK = "HG_V6_OK"
    private const val MARK_V6_MISSING = "HG_V6_MISSING"
    private const val MARK_V6_UNKNOWN = "HG_V6_UNKNOWN"
}
