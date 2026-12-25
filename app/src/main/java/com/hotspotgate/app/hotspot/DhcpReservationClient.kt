package com.hotspotgate.app.hotspot

import android.content.Context
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DhcpReservationLookup(
    val available: Boolean,
    val hookLoaded: Boolean = false,
    val ip: String? = null,
    val manual: Boolean = false,
    val error: String? = null,
)

object DhcpReservationClient {
    private val uri = Uri.parse("content://com.hotspotgate.chopindhcp.reservations/leases")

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
