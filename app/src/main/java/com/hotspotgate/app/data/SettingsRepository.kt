package com.hotspotgate.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hotspotgate")

/** 热点配置的持久化读写。 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val SSID = stringPreferencesKey("ssid")
        val PASSWORD = stringPreferencesKey("password")
        val SECURITY = stringPreferencesKey("security")
        val BAND = stringPreferencesKey("band")
        val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val AUTO_ENABLE_HOTSPOT = booleanPreferencesKey("auto_enable_hotspot")
        val KEEP_ALIVE = booleanPreferencesKey("keep_hotspot_alive")
        val PRECISE_TRAFFIC = booleanPreferencesKey("precise_client_traffic")
        val WEB_PORT = intPreferencesKey("web_port")
        val WEB_AUTH_ENABLED = booleanPreferencesKey("web_auth_enabled")
        val WEB_AUTH_USERNAME = stringPreferencesKey("web_auth_username")
        val WEB_AUTH_SALT = stringPreferencesKey("web_auth_salt")
        val WEB_AUTH_HASH = stringPreferencesKey("web_auth_hash")
        val REFRESH_INTERVAL = longPreferencesKey("refresh_interval_ms")
        val LAST_AP_INTERFACE = stringPreferencesKey("last_ap_interface")
        val DESIRED_HOTSPOT_ON = booleanPreferencesKey("desired_hotspot_on")
        val QUOTA_ENABLED = booleanPreferencesKey("quota_enabled")
        val QUOTA_LIMIT = longPreferencesKey("quota_limit_bytes")
        val QUOTA_PERIOD = stringPreferencesKey("quota_period")
        val QUOTA_RESET_DAY = intPreferencesKey("quota_reset_day")
    }

    val configFlow: Flow<HotspotConfig> = context.dataStore.data.map { it.toConfig() }

    suspend fun current(): HotspotConfig = ensurePassword(configFlow.first())

    /**
     * 首次运行时给这台设备生成一个专属的随机密码。
     *
     * 之所以不在 [HotspotConfig] 里写一个固定默认值：那个值会随开源代码公开，
     * 于是所有没改过密码的安装都共用同一把钥匙，物理范围内的任何人翻一眼代码就能连进来。
     * 每台设备各自随机，这个问题就不存在了——用户当然还可以在设置里改成自己喜欢的。
     */
    private suspend fun ensurePassword(config: HotspotConfig): HotspotConfig {
        if (config.password.isNotEmpty()) return config
        val generated = generatePassword()
        context.dataStore.edit { prefs -> prefs[Keys.PASSWORD] = generated }
        return config.copy(password = generated)
    }

    /** 12 位随机密码。去掉了 0/o/1/l/i 这些抄起来会认错的字符。 */
    private fun generatePassword(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = java.security.SecureRandom()
        return (1..12).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    suspend fun update(transform: (HotspotConfig) -> HotspotConfig) {
        context.dataStore.edit { prefs ->
            val updated = transform(prefs.toConfig())
            prefs[Keys.SSID] = updated.ssid
            prefs[Keys.PASSWORD] = updated.password
            prefs[Keys.SECURITY] = updated.security.name
            prefs[Keys.BAND] = updated.band.name
            prefs[Keys.AUTO_START_ON_BOOT] = updated.autoStartOnBoot
            prefs[Keys.AUTO_ENABLE_HOTSPOT] = updated.autoEnableHotspot
            prefs[Keys.KEEP_ALIVE] = updated.keepHotspotAlive
            prefs[Keys.PRECISE_TRAFFIC] = updated.preciseClientTraffic
            prefs[Keys.WEB_PORT] = updated.webPort
            prefs[Keys.WEB_AUTH_ENABLED] = updated.webAuthEnabled
            prefs[Keys.WEB_AUTH_USERNAME] = updated.webAuthUsername
            prefs[Keys.WEB_AUTH_SALT] = updated.webAuthSalt
            prefs[Keys.WEB_AUTH_HASH] = updated.webAuthHash
            prefs[Keys.REFRESH_INTERVAL] = updated.refreshIntervalMs
            prefs[Keys.LAST_AP_INTERFACE] = updated.lastApInterface
            prefs[Keys.DESIRED_HOTSPOT_ON] = updated.desiredHotspotOn
            prefs[Keys.QUOTA_ENABLED] = updated.quotaEnabled
            prefs[Keys.QUOTA_LIMIT] = updated.quotaLimitBytes
            prefs[Keys.QUOTA_PERIOD] = updated.quotaPeriod.name
            prefs[Keys.QUOTA_RESET_DAY] = updated.quotaResetDay
        }
    }

    private fun Preferences.toConfig(): HotspotConfig {
        val defaults = HotspotConfig()
        return HotspotConfig(
            ssid = this[Keys.SSID] ?: defaults.ssid,
            password = this[Keys.PASSWORD] ?: defaults.password,
            security = this[Keys.SECURITY]?.let { name ->
                runCatching { SecurityType.valueOf(name) }.getOrNull()
            } ?: defaults.security,
            band = this[Keys.BAND]?.let { name ->
                runCatching { Band.valueOf(name) }.getOrNull()
            } ?: defaults.band,
            autoStartOnBoot = this[Keys.AUTO_START_ON_BOOT] ?: defaults.autoStartOnBoot,
            autoEnableHotspot = this[Keys.AUTO_ENABLE_HOTSPOT] ?: defaults.autoEnableHotspot,
            keepHotspotAlive = this[Keys.KEEP_ALIVE] ?: defaults.keepHotspotAlive,
            preciseClientTraffic = this[Keys.PRECISE_TRAFFIC] ?: defaults.preciseClientTraffic,
            webPort = this[Keys.WEB_PORT] ?: defaults.webPort,
            webAuthEnabled = this[Keys.WEB_AUTH_ENABLED] ?: defaults.webAuthEnabled,
            webAuthUsername = this[Keys.WEB_AUTH_USERNAME] ?: defaults.webAuthUsername,
            webAuthSalt = this[Keys.WEB_AUTH_SALT] ?: defaults.webAuthSalt,
            webAuthHash = this[Keys.WEB_AUTH_HASH] ?: defaults.webAuthHash,
            refreshIntervalMs = this[Keys.REFRESH_INTERVAL] ?: defaults.refreshIntervalMs,
            lastApInterface = this[Keys.LAST_AP_INTERFACE] ?: defaults.lastApInterface,
            desiredHotspotOn = this[Keys.DESIRED_HOTSPOT_ON] ?: defaults.desiredHotspotOn,
            quotaEnabled = this[Keys.QUOTA_ENABLED] ?: defaults.quotaEnabled,
            quotaLimitBytes = this[Keys.QUOTA_LIMIT] ?: defaults.quotaLimitBytes,
            quotaPeriod = this[Keys.QUOTA_PERIOD]?.let { name ->
                runCatching { QuotaPeriod.valueOf(name) }.getOrNull()
            } ?: defaults.quotaPeriod,
            quotaResetDay = this[Keys.QUOTA_RESET_DAY] ?: defaults.quotaResetDay,
        )
    }
}
