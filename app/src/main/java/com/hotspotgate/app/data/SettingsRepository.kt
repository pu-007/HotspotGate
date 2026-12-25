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
        val LAN_DOMAIN_ENABLED = booleanPreferencesKey("lan_domain_enabled")
        val LAN_DOMAIN = stringPreferencesKey("lan_domain")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_AP_INTERFACE = stringPreferencesKey("last_ap_interface")
        val DESIRED_HOTSPOT_ON = booleanPreferencesKey("desired_hotspot_on")
        val CONFIG_VERSION = intPreferencesKey("config_version")

        /** 旧版「全局流量上限」留下的键。功能已并入按卡上限，迁移时清掉。 */
        val LEGACY_QUOTA = listOf(
            booleanPreferencesKey("quota_enabled"),
            longPreferencesKey("quota_limit_bytes"),
            stringPreferencesKey("quota_period"),
            intPreferencesKey("quota_reset_day"),
        )
    }

    val configFlow: Flow<HotspotConfig> = context.dataStore.data.map { it.toConfig() }

    suspend fun current(): HotspotConfig {
        migrateIfNeeded()
        return ensurePassword(configFlow.first())
    }

    @Volatile
    private var migrated = false

    /**
     * 「这件事只做一次」的标记：第一次调用返回 true 并记下来，之后都返回 false。
     * 用在一次性的数据修复上，标记跟配置存在一起，卸载重装才会重来。
     */
    suspend fun claimOnce(name: String): Boolean {
        val key = booleanPreferencesKey("once_$name")
        var claimed = false
        context.dataStore.edit { prefs ->
            if (prefs[key] != true) {
                prefs[key] = true
                claimed = true
            }
        }
        return claimed
    }

    /**
     * 一次性的配置升级。
     *
     * v2：刷新间隔的默认值从 3 秒改成了 2 秒。还停在旧默认值上的说明用户压根没动过它，
     * 顺手挪到新默认；手动选过别的档位的不碰。旧的全局流量上限一并清掉——
     * 那个功能已经并进了按卡设置的上限，留着只会让人以为它还管用。
     */
    private suspend fun migrateIfNeeded() {
        if (migrated) return
        context.dataStore.edit { prefs ->
            val version = prefs[Keys.CONFIG_VERSION] ?: 1
            if (version < 2) {
                if (prefs[Keys.REFRESH_INTERVAL] == 3_000L) prefs[Keys.REFRESH_INTERVAL] = 2_000L
                Keys.LEGACY_QUOTA.forEach { prefs.remove(it) }
            }
            if (version < 3 && prefs[Keys.SECURITY] == "WPA3_TRANSITION") {
                prefs[Keys.SECURITY] = SecurityType.WPA2.name
            }
            if (version < CURRENT_CONFIG_VERSION) prefs[Keys.CONFIG_VERSION] = CURRENT_CONFIG_VERSION
        }
        migrated = true
    }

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
            prefs[Keys.LAN_DOMAIN_ENABLED] = updated.lanDomainEnabled
            prefs[Keys.LAN_DOMAIN] = updated.lanDomain
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.LAST_AP_INTERFACE] = updated.lastApInterface
            prefs[Keys.DESIRED_HOTSPOT_ON] = updated.desiredHotspotOn
        }
    }

    private fun Preferences.toConfig(): HotspotConfig {
        val defaults = HotspotConfig()
        return HotspotConfig(
            ssid = this[Keys.SSID] ?: defaults.ssid,
            password = this[Keys.PASSWORD] ?: defaults.password,
            security = enumOrNull<SecurityType>(this[Keys.SECURITY]) ?: defaults.security,
            band = enumOrNull<Band>(this[Keys.BAND]) ?: defaults.band,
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
            lanDomainEnabled = this[Keys.LAN_DOMAIN_ENABLED] ?: defaults.lanDomainEnabled,
            lanDomain = this[Keys.LAN_DOMAIN] ?: defaults.lanDomain,
            themeMode = enumOrNull<ThemeMode>(this[Keys.THEME_MODE]) ?: defaults.themeMode,
            lastApInterface = this[Keys.LAST_AP_INTERFACE] ?: defaults.lastApInterface,
            desiredHotspotOn = this[Keys.DESIRED_HOTSPOT_ON] ?: defaults.desiredHotspotOn,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() }

    private companion object {
        const val CURRENT_CONFIG_VERSION = 3
    }
}
