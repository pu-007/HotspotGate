package com.hotspotgate.app.web

import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.db.DeviceProfile
import com.hotspotgate.app.data.db.DeviceUsage
import com.hotspotgate.app.hotspot.ChartSeries
import com.hotspotgate.app.sim.SimCard
import org.json.JSONArray
import org.json.JSONObject

/**
 * 把状态序列化成 Web 前端消费的 JSON。字段约定见 `docs/design-system.md` 第 10 节。
 *
 * 手写而不是引入序列化框架：字段就这么几个，手写反而更容易控制对外契约。
 * 注意**不要**把热点密码放进来——Web 后台是局域网可见的，密码只在 App 里展示。
 */
object StateJson {

    /** App 版本号，由 Web 服务启动时填进来，关于页要显示。 */
    @Volatile
    var appVersion: String = ""

    fun encode(state: GateState): String {
        val status = state.status
        val config = state.config
        val traffic = state.traffic

        val root = JSONObject().apply {
            put("hotspot", JSONObject().apply {
                put("enabled", status.enabled)
                put("busy", status.busy)
                put("ssid", config.ssid)
                put("security", config.security.label)
                put("securityValue", config.security.name)
                put("band", config.band.label)
                put("bandValue", config.band.cmdValue)
                // 密码不出局域网。即便开着登录保护，也没有任何理由让浏览器拿到明文：
                // 改密码是「只写」的，扫码入网用的二维码由 /api/qr.png 单独出图。
                put("gatewayIp", status.gatewayIpv4.orNull())
                put("interface", status.interfaceName.orNull())
                put("webUrl", status.webUrl(config.webPort).orNull())
                put("domainUrl", state.domainWebUrl.orNull())
                put("clientCount", status.clientCount)
                put("rootAvailable", status.rootAvailable)
                put("batteryPercent", status.batteryPercent)
                put("batteryCharging", status.batteryCharging)
                put("batteryPlugged", status.batteryPlugged)
                put("uptimeMs", status.uptimeMs)
                put("error", status.error.orNull())
            })

            put("access", JSONObject().apply {
                put("domain", state.access.domain)
                put("domainEnabled", state.access.enabled)
                put("domainActive", state.access.active)
                put("domainError", state.access.error.orNull())
                put("port", config.webPort)
                put("authEnabled", config.webAuthEnabled)
            })

            put("traffic", JSONObject().apply {
                put("totalRx", traffic.totalRx)
                put("totalTx", traffic.totalTx)
                put("rxRate", traffic.rxRate)
                put("txRate", traffic.txRate)
                put("todayRx", traffic.todayRx)
                put("todayTx", traffic.todayTx)
                put("perClientAvailable", traffic.perClientAvailable)
                put("capturedAt", traffic.capturedAt)
            })

            put("rates", JSONArray().apply {
                state.rateHistory.forEach { sample ->
                    put(JSONObject().apply {
                        put("t", sample.at)
                        put("rx", sample.rx)
                        put("tx", sample.tx)
                    })
                }
            })

            put("clients", JSONArray().apply {
                state.clients.forEach { put(encodeClient(it)) }
            })

            put("sims", JSONArray().apply {
                state.sims.forEach { put(encodeSim(it)) }
            })

            put("settings", JSONObject().apply {
                put("autoStartOnBoot", config.autoStartOnBoot)
                put("autoEnableHotspot", config.autoEnableHotspot)
                put("keepHotspotAlive", config.keepHotspotAlive)
                put("preciseClientTraffic", config.preciseClientTraffic)
                put("refreshIntervalMs", config.refreshIntervalMs)
            })

            put("server", JSONObject().apply {
                put("port", config.webPort)
                put("refreshIntervalMs", config.refreshIntervalMs)
                put("version", appVersion)
            })
        }

        return root.toString()
    }

    private fun encodeClient(client: ClientDevice) = JSONObject().apply {
        put("id", client.id)
        put("name", client.name.orNull())
        put("ip", client.ip)
        put("mac", client.mac.orNull())
        put("connectedMillis", client.connectedMillis)
        put("firstSeenAt", client.firstSeenAt)
        put("lastSeenAt", client.lastSeenAt)
        put("rxBytes", client.rxBytes)
        put("txBytes", client.txBytes)
        put("rxRate", client.rxRate)
        put("txRate", client.txRate)
        put("lifetimeRxBytes", client.lifetimeRxBytes)
        put("lifetimeTxBytes", client.lifetimeTxBytes)
        put("trafficAvailable", client.trafficAvailable)
        put("online", client.online)
        // 设备类型让前端决定用哪个图标
        put("kind", client.kind.name)
        put("kindLabel", client.kind.displayName)
        put("kindEvidence", client.kindEvidence.orNull())
        put("model", client.modelIdentifier.orNull())
        put("group", client.groupName.orNull())
        put("tags", JSONArray().apply { client.tags.forEach { put(it) } })
    }

    private fun encodeSim(sim: SimCard) = JSONObject().apply {
        put("subId", sim.subId)
        put("slotIndex", sim.slotIndex)
        put("carrierName", sim.carrierName)
        put("displayName", sim.displayName)
        put("generation", sim.generation.name)
        put("generationLabel", sim.generation.label)
        put("signalLevel", sim.signalLevel)
        put("signalDbm", sim.signalDbm ?: JSONObject.NULL)
        put("signalLabel", sim.signalLabel)
        put("isDefaultData", sim.isDefaultData)
        put("dataEnabled", sim.dataEnabled)
        put("inService", sim.inService)
        put("preference", sim.preference.name)
        put("preferenceLabel", sim.preference.label)
        put("radioDegraded", sim.radioDegraded)
        put("radioSummary", sim.radioSummary)
        put("weakOn5g", sim.weakOn5g)
        put("consumedBytes", sim.consumedBytes)
        put("limitBytes", sim.limitBytes)
        put("remainingBytes", sim.remainingBytes)
        put("usedRatio", sim.usedRatio.toDouble())
        put("quotaEnabled", sim.quotaEnabled)
        put("breached", sim.breached)
        put("periodStartAt", sim.periodStartAt)
        put("periodEndAt", sim.periodEndAt)
        put("period", sim.period.name)
        put("resetDay", sim.resetDay)
    }

    /** 全部设备档案（含离线）。[online] 是当前在线设备的 MAC → 实时 IP。 */
    fun encodeDevices(profiles: List<DeviceProfile>, online: Map<String, String>): String =
        JSONObject().apply {
            put("devices", JSONArray().apply {
                profiles.forEach { profile ->
                    put(JSONObject().apply {
                        put("mac", profile.mac)
                        put("name", profile.displayName)
                        put("kind", profile.kind.name)
                        put("kindLabel", profile.kind.displayName)
                        put("model", profile.modelIdentifier.orNull())
                        put("group", profile.groupName.orNull())
                        put("tags", JSONArray().apply { profile.tagList.forEach { put(it) } })
                        put("lastIp", (online[profile.mac] ?: profile.lastIp).orNull())
                        put("firstSeenAt", profile.firstSeenAt)
                        put("lastSeenAt", profile.lastSeenAt)
                        put("online", profile.mac in online)
                        put("lifetimeRxBytes", profile.totalRxBytes)
                        put("lifetimeTxBytes", profile.totalTxBytes)
                    })
                }
            })
        }.toString()

    /** 流量时间序列。空桶已经补零，前端直接画。 */
    fun encodeSeries(series: ChartSeries): String =
        JSONObject().apply {
            put("bucketMs", series.bucketMs)
            put("points", JSONArray().apply {
                series.points.forEach { point ->
                    put(JSONObject().apply {
                        put("t", point.bucketStart)
                        put("rx", point.rxBytes)
                        put("tx", point.txBytes)
                    })
                }
            })
        }.toString()

    /** 各设备在某段时间内的用量排行。 */
    fun encodeUsage(usage: List<DeviceUsage>, profiles: Map<String, DeviceProfile>): String =
        JSONObject().apply {
            put("devices", JSONArray().apply {
                usage.forEach { item ->
                    val profile = profiles[item.mac]
                    put(JSONObject().apply {
                        put("mac", item.mac)
                        put("name", profile?.displayName ?: item.mac)
                        put("kind", profile?.kind?.name ?: "UNKNOWN")
                        put("rx", item.rxBytes)
                        put("tx", item.txBytes)
                        put("total", item.rxBytes + item.txBytes)
                    })
                }
            })
        }.toString()

    fun ok(extra: JSONObject.() -> Unit = {}): String =
        JSONObject().apply { put("ok", true); extra() }.toString()

    fun error(message: String): String =
        JSONObject().apply { put("ok", false); put("error", message) }.toString()

    private fun Any?.orNull(): Any = this ?: JSONObject.NULL
}
