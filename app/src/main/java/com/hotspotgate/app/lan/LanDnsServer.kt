package com.hotspotgate.app.lan

import com.hotspotgate.app.core.Ipv4
import com.hotspotgate.app.core.Ipv4Network
import com.hotspotgate.app.core.Logx
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException

/**
 * 只回答一个域名的 DNS 小服务。
 *
 * 它不是完整的递归解析器，也不需要是：防火墙只把「问固定域名」的那种包转过来，
 * 别的查询压根到不了这里。所以这里只做三件事——
 * 问 A 记录就回网关地址；问别的类型（AAAA、HTTPS…）回「这个名字在、但没有这种记录」；
 * 格式不对或者名字不归我管就回拒绝。
 *
 * 报文来自局域网里的任意设备，按不可信输入处理：越界、压缩指针、超长一律不接。
 */
class LanDnsServer(
    private val bindAddress: String,
    private val port: Int,
    private val network: Ipv4Network,
    /** 名字归我管就返回要回答的 IPv4，不归我管返回 null。 */
    private val resolve: (String) -> String?,
) {

    @Volatile
    private var socket: DatagramSocket? = null
    private var worker: Thread? = null

    /** 最近一次回答的时刻，诊断用。 */
    @Volatile
    var lastAnsweredAt: Long = 0L
        private set

    val isRunning: Boolean
        get() = socket?.isClosed == false && worker?.isAlive == true

    /** 绑定端口并开始应答。端口被占用之类的情况返回 false，不抛异常。 */
    fun start(): Boolean {
        if (isRunning) return true
        // 地址先在外面建好：写在 DatagramSocket 的 apply 里，`port` 会解析成 socket 自己的
        // 远端端口（未连接时是 -1），而不是这里的构造参数
        val endpoint = InetSocketAddress(InetAddress.getByName(bindAddress), port)
        val bound = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                bind(endpoint)
            }
        }.getOrElse {
            Logx.w("固定域名的 DNS 服务绑定 $bindAddress:$port 失败：${it.message}")
            return false
        }

        socket = bound
        worker = Thread({ serve(bound) }, "hg-lan-dns").apply {
            isDaemon = true
            start()
        }
        Logx.i("固定域名的 DNS 服务已在 $bindAddress:$port 应答")
        return true
    }

    fun stop() {
        socket?.close()
        socket = null
        worker = null
    }

    private fun serve(socket: DatagramSocket) {
        val buffer = ByteArray(MAX_QUERY_BYTES)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: SocketException) {
                break // stop() 关掉了 socket，正常退出
            } catch (e: Exception) {
                Logx.d("DNS 收包异常：${e.message}")
                continue
            }

            // 只理热点里的设备。绑定地址已经挡掉了外网，这里再保一道，免得被当成反射放大器
            if (!network.contains(packet.address.address)) continue

            val reply = runCatching { answer(packet.data, packet.length) }.getOrNull() ?: continue
            runCatching {
                socket.send(DatagramPacket(reply, reply.size, packet.socketAddress))
                lastAnsweredAt = System.currentTimeMillis()
            }
        }
    }

    /** 构造应答。返回 null 表示这个包连回都不值得回（比如本身就是个应答）。 */
    internal fun answer(data: ByteArray, length: Int): ByteArray? {
        if (length < HEADER_BYTES) return null

        val flags = u16(data, 2)
        if (flags and FLAG_QR != 0) return null // 是应答不是查询
        val opcode = (flags shr 11) and 0xF
        val questions = u16(data, 4)

        if (opcode != 0) return reply(data, flags, RCODE_NOTIMP, questionEnd = HEADER_BYTES, questionCount = 0)
        if (questions != 1) return reply(data, flags, RCODE_FORMERR, questionEnd = HEADER_BYTES, questionCount = 0)

        // 问题段里的名字不会有压缩指针，碰到就当格式错误
        val labels = ArrayList<String>(4)
        var offset = HEADER_BYTES
        while (true) {
            if (offset >= length) return reply(data, flags, RCODE_FORMERR, HEADER_BYTES, 0)
            val labelLength = data[offset].toInt() and 0xFF
            if (labelLength == 0) {
                offset++
                break
            }
            if (labelLength > 63 || offset + 1 + labelLength > length) {
                return reply(data, flags, RCODE_FORMERR, HEADER_BYTES, 0)
            }
            labels += String(data, offset + 1, labelLength, Charsets.US_ASCII)
            offset += 1 + labelLength
        }
        if (offset + 4 > length) return reply(data, flags, RCODE_FORMERR, HEADER_BYTES, 0)

        val qtype = u16(data, offset)
        val qclass = u16(data, offset + 2)
        val questionEnd = offset + 4

        val name = labels.joinToString(".").lowercase()
        val target = resolve(name) ?: return reply(data, flags, RCODE_REFUSED, questionEnd, 1)

        val wantsAddress = (qtype == TYPE_A || qtype == TYPE_ANY) && (qclass == CLASS_IN || qclass == CLASS_ANY)
        val address = if (wantsAddress) Ipv4.toBytes(target) else null
        return reply(data, flags, RCODE_OK, questionEnd, 1, address)
    }

    private fun reply(
        query: ByteArray,
        queryFlags: Int,
        rcode: Int,
        questionEnd: Int,
        questionCount: Int,
        address: ByteArray? = null,
    ): ByteArray {
        val answerBytes = if (address != null) ANSWER_BYTES else 0
        val out = ByteArray(questionEnd + answerBytes)

        // 头：ID 原样带回；QR=1、AA=1、RA=1，RD 照抄请求方的
        out[0] = query[0]
        out[1] = query[1]
        val flags = FLAG_QR or (queryFlags and (0xF shl 11)) or FLAG_AA or
            (queryFlags and FLAG_RD) or FLAG_RA or rcode
        put16(out, 2, flags)
        put16(out, 4, questionCount)
        put16(out, 6, if (address != null) 1 else 0)
        put16(out, 8, 0)
        put16(out, 10, 0)

        // 问题段原样抄回
        if (questionCount > 0) System.arraycopy(query, HEADER_BYTES, out, HEADER_BYTES, questionEnd - HEADER_BYTES)

        if (address != null) {
            var p = questionEnd
            // 名字用压缩指针指回问题段（偏移 12）
            out[p++] = 0xC0.toByte(); out[p++] = 0x0C
            put16(out, p, TYPE_A); p += 2
            put16(out, p, CLASS_IN); p += 2
            put32(out, p, TTL_SECONDS); p += 4
            put16(out, p, 4); p += 2
            System.arraycopy(address, 0, out, p, 4)
        }
        return out
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun put16(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value ushr 8).toByte()
        out[offset + 1] = value.toByte()
    }

    private fun put32(out: ByteArray, offset: Int, value: Int) {
        put16(out, offset, value ushr 16)
        put16(out, offset + 2, value and 0xFFFF)
    }

    private companion object {
        /** 普通 DNS 查询不会超过 512 字节，带 EDNS 也就多几十字节，留点余量。 */
        const val MAX_QUERY_BYTES = 1232
        const val HEADER_BYTES = 12
        const val ANSWER_BYTES = 16

        const val FLAG_QR = 0x8000
        const val FLAG_AA = 0x0400
        const val FLAG_RD = 0x0100
        const val FLAG_RA = 0x0080

        const val RCODE_OK = 0
        const val RCODE_FORMERR = 1
        const val RCODE_NOTIMP = 4
        const val RCODE_REFUSED = 5

        const val TYPE_A = 1
        const val TYPE_ANY = 255
        const val CLASS_IN = 1
        const val CLASS_ANY = 255

        /**
         * 一分钟。热点重开后网关可能换地址，缓存太久会让设备拿着旧地址打不开后台；
         * 太短又没必要，一分钟刚好。
         */
        const val TTL_SECONDS = 60
    }
}
