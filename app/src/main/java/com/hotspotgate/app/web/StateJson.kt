package com.hotspotgate.app.web

import com.hotspotgate.app.data.GateState
import com.hotspotgate.app.data.db.DeviceUsage
import com.hotspotgate.app.data.db.TrafficPoint
import com.hotspotgate.app.hotspot.QuotaSnapshot
import org.json.JSONArray
import org.json.JSONObject

/**
 * 把状态序列化成 Web 前端消费的 JSON。
 *
 * 手写而不是引入序列化框架：字段就这么几个，手写反而更容易控制对外契约。
 * 注意**不要**把热点密码放进来——Web 后台是局域网可见的，密码只在 App 里展示。
 */
object StateJson {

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
                // 密码不出局域网。Web 后台没有登录，谁连上热点都能打开这个页面，
                // 把密码明文吐出去等于让所有客人拿到永久钥匙。改密码是「只写」的。
                put("gatewayIp", status.gatewayIpv4 ?: JSONObject.NULL)
                put("interface", status.interfaceName ?: JSONObject.NULL)
                put("webUrl", status.webUrl(config.webPort) ?: JSONObject.NULL)
                put("clientCount", status.clientCount)
                put("rootAvailable", status.rootAvailable)
                put("uptimeMs", status.uptimeMs)
                put("error", status.error ?: JSONObject.NULL)
            })

            put("traffic", JSONObject().apply {
                put("totalRx", traffic.totalRx)
                put("totalTx", traffic.totalTx)
                put("rxRate", traffic.rxRate)
                put("txRate", traffic.txRate)
                put("perClientAvailable", traffic.perClientAvailable)
                put("capturedAt", traffic.capturedAt)
            })

            put("clients", JSONArray().apply {
                state.clients.forEach { put(encodeClient(it)) }
            })

            put("quota", state.quota?.let(::encodeQuota) ?: JSONObject.NULL)

            put("sims", JSONArray().apply {
                state.sims.forEach { put(encodeSim(it)) }
            })

            put("server", JSONObject().apply {
                put("port", config.webPort)
                put("refreshIntervalMs", config.refreshIntervalMs)
            })
        }

        return root.toString()
    }

    private fun encodeClient(client: com.hotspotgate.app.data.ClientDevice) = JSONObject().apply {
        put("id", client.id)
        put("name", client.name ?: JSONObject.NULL)
        put("ip", client.ip)
        put("mac", client.mac ?: JSONObject.NULL)
        put("connectedMillis", client.connectedMillis)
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
        put("kindEvidence", client.kindEvidence ?: JSONObject.NULL)
        put("model", client.modelIdentifier ?: JSONObject.NULL)
        put("group", client.groupName ?: JSONObject.NULL)
        put("tags", JSONArray().apply { client.tags.forEach { put(it) } })
    }

    private fun encodeSim(sim: com.hotspotgate.app.sim.SimCard) = JSONObject().apply {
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
    }

    private fun encodeQuota(quota: QuotaSnapshot) = JSONObject().apply {
        put("enabled", quota.enabled)
        put("limitBytes", quota.limitBytes)
        put("consumedBytes", quota.consumedBytes)
        put("remainingBytes", quota.remainingBytes)
        put("usedRatio", quota.usedRatio.toDouble())
        put("periodStartAt", quota.periodStartAt)
        put("periodEndAt", quota.periodEndAt)
        put("breached", quota.breached)
        put("breachedAt", quota.breachedAt)
    }

    /** 流量时间序列。 */
    fun encodeSeries(points: List<TrafficPoint>, bucketMs: Long): String =
        JSONObject().apply {
            put("bucketMs", bucketMs)
            put("points", JSONArray().apply {
                points.forEach { point ->
                    put(JSONObject().apply {
                        put("t", point.bucketStart)
                        put("rx", point.rxBytes)
                        put("tx", point.txBytes)
                    })
                }
            })
        }.toString()

    /** 各设备在某段时间内的用量排行。 */
    fun encodeUsage(usage: List<DeviceUsage>, names: Map<String, String>): String =
        JSONObject().apply {
            put("devices", JSONArray().apply {
                usage.forEach { item ->
                    put(JSONObject().apply {
                        put("mac", item.mac)
                        put("name", names[item.mac] ?: item.mac)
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
}
