package com.hotspotgate.app.hotspot

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.db.DeviceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DhcpReservationLookup(
    val available: Boolean,
    val hookLoaded: Boolean = false,
    val ip: String? = null,
    val manual: Boolean = false,
    val activeIp: String? = null,
    val error: String? = null,
)

data class DhcpServiceStatus(
    val checked: Boolean = false,
    val available: Boolean = false,
    val hookLoaded: Boolean = false,
)

object DhcpReservationClient {
    private val uri = Uri.parse("content://com.hotspotgate.chopindhcp.reservations/leases")

    suspend fun serviceStatus(context: Context): DhcpServiceStatus = withContext(Dispatchers.IO) {
        try {
            val result = context.contentResolver.call(uri, "status", null, Bundle.EMPTY)
            DhcpServiceStatus(
                checked = true,
                available = result?.getBoolean("ok") == true,
                hookLoaded = result?.getBoolean("hookStarted") == true,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            DhcpServiceStatus(checked = true)
        }
    }

    // Called on IO. The provider records a successful import so deleting a reservation sticks.
    fun importRecent(context: Context, clients: List<ClientDevice>, profiles: Collection<DeviceProfile>): Boolean {
        val rows = linkedMapOf<String, Bundle>()
        fun add(mac: String?, ip: String?, seen: Long) {
            if (mac == null || ip == null || !ip.startsWith("192.168.77.") || rows.size >= 254) return
            rows.putIfAbsent(mac.lowercase(), Bundle().apply {
                putString("mac", mac)
                putString("ip", ip)
                putLong("lastSeenAt", seen)
            })
        }
        val now = System.currentTimeMillis()
        clients.forEach { add(it.mac, it.ip, now) }
        profiles.sortedByDescending { it.lastSeenAt }.forEach { add(it.mac, it.lastIp, it.lastSeenAt) }
        if (rows.isEmpty()) return false
        val input = Bundle().apply { putParcelableArrayList("reservations", ArrayList(rows.values)) }
        return try {
            context.contentResolver.call(uri, "import", null, input)?.getBoolean("complete") == true
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false // Module absent, locked or still starting. Retry on a later scan.
        }
    }

    suspend fun lookup(context: Context, mac: String): DhcpReservationLookup = withContext(Dispatchers.IO) {
        try {
            val input = Bundle().apply { putString("mac", mac) }
            val result = context.contentResolver.call(uri, "lookup", null, input)
                ?: return@withContext DhcpReservationLookup(false, error = "DHCP 地址保留模块没有响应")
            if (!result.getBoolean("ok")) {
                return@withContext DhcpReservationLookup(false, error = result.getString("error"))
            }
            val hookStatus = context.contentResolver.call(uri, "status", null, Bundle.EMPTY)
            DhcpReservationLookup(
                available = true,
                hookLoaded = hookStatus?.getBoolean("hookStarted") == true,
                ip = result.takeIf { it.getBoolean("found") }?.getString("ip"),
                manual = result.getBoolean("manual"),
                activeIp = result.getString("activeIp"),
            )
        } catch (error: Exception) {
            DhcpReservationLookup(false, error = error.message ?: "DHCP 地址保留模块未安装")
        }
    }

    suspend fun save(context: Context, mac: String, ip: String?): HotspotActionResult = withContext(Dispatchers.IO) {
        try {
            val input = Bundle().apply {
                putString("mac", mac)
                ip?.let { putString("ip", it) }
            }
            val result = context.contentResolver.call(uri, if (ip == null) "remove" else "reserve", null, input)
                ?: return@withContext HotspotActionResult.Failure("DHCP 地址保留模块没有响应")
            if (result.getBoolean("ok")) HotspotActionResult.Success(null)
            else HotspotActionResult.Failure(result.getString("error") ?: "保存 DHCP 地址保留失败")
        } catch (error: Exception) {
            HotspotActionResult.Failure(error.message ?: "DHCP 地址保留模块未安装或未启用")
        }
    }
}
