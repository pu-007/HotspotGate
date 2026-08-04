package com.hotspotgate.app.discovery

import android.content.Context
import android.net.wifi.WifiManager
import com.hotspotgate.app.core.Logx
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import kotlin.concurrent.thread

/**
 * 被动监听局域网上的 mDNS 广播。
 *
 * 只收不发：设备本来就在不停地宣告自己的服务，安静听着就够了，
 * 不用主动发查询去打扰整个网络。
 *
 * 两个容易踩的坑：
 * 1. Android 默认会把组播包过滤掉，必须持有 MulticastLock；
 * 2. 手机上同时有移动数据和热点两张网卡，socket 得显式绑到热点那张，
 *    否则收到的是上游网络的组播。
 */
class MdnsListener(
    private val context: Context,
    private val onHint: (DeviceHint) -> Unit,
) {

    private companion object {
        const val MDNS_ADDRESS = "224.0.0.251"
        const val MDNS_PORT = 5353
        const val BUFFER_SIZE = 8192
        const val SOCKET_TIMEOUT_MS = 3_000
    }

    @Volatile
    private var running = false
    private var worker: Thread? = null
    private var socket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var boundInterface: String? = null

    /** 在指定网卡上开始监听。网卡换了会自动重建 socket。 */
    @Synchronized
    fun start(interfaceName: String) {
        if (running && boundInterface == interfaceName) return
        stop()

        boundInterface = interfaceName
        running = true
        worker = thread(name = "mdns-listener", isDaemon = true) { loop(interfaceName) }
    }

    @Synchronized
    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
        multicastLock = null
        worker = null
        boundInterface = null
    }

    private fun loop(interfaceName: String) {
        val networkInterface = runCatching { NetworkInterface.getByName(interfaceName) }.getOrNull()
        if (networkInterface == null) {
            Logx.w("mDNS：找不到网卡 $interfaceName，跳过监听")
            running = false
            return
        }

        acquireMulticastLock()

        val group = InetAddress.getByName(MDNS_ADDRESS)
        val socket = runCatching {
            MulticastSocket(MDNS_PORT).apply {
                reuseAddress = true
                soTimeout = SOCKET_TIMEOUT_MS
                networkInterface.let { this.networkInterface = it }
                joinGroup(InetSocketAddress(group, MDNS_PORT), networkInterface)
            }
        }.getOrElse { error ->
            Logx.w("mDNS：socket 建立失败", error)
            running = false
            releaseMulticastLock()
            return
        }
        this.socket = socket

        Logx.i("mDNS 监听已启动（$interfaceName）")
        val buffer = ByteArray(BUFFER_SIZE)

        while (running) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                handlePacket(packet)
            } catch (_: java.net.SocketTimeoutException) {
                // 正常：这段时间没有设备说话
            } catch (e: Exception) {
                if (running) Logx.d("mDNS 接收异常：${e.message}")
                break
            }
        }

        runCatching { socket.leaveGroup(InetSocketAddress(group, MDNS_PORT), networkInterface) }
        runCatching { socket.close() }
        releaseMulticastLock()
        Logx.i("mDNS 监听已停止")
    }

    private fun handlePacket(packet: DatagramPacket) {
        val sourceIp = packet.address?.hostAddress ?: return
        // 只处理 IPv4 来源，客户端的 IPv6 链路本地地址关联不到 ARP 表里的 MAC
        if (!sourceIp.contains('.')) return

        val message = DnsMessageParser.parse(packet.data, packet.length) ?: return
        val hint = MdnsAnalyzer.analyze(sourceIp, message) ?: return
        onHint(hint)
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifiManager = context.applicationContext.getSystemService(WifiManager::class.java)
            multicastLock = wifiManager?.createMulticastLock("hotspotgate-mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.onFailure { Logx.d("mDNS：获取 MulticastLock 失败，组播可能收不到") }
    }

    private fun releaseMulticastLock() {
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
        multicastLock = null
    }
}
