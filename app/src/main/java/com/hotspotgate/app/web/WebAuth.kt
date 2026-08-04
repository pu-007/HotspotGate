package com.hotspotgate.app.web

import android.util.Base64
import com.hotspotgate.app.core.Logx
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Web 后台的访问凭据。
 *
 * 密码只存 PBKDF2 派生值和盐，**不存明文也不可逆推**。
 * 这台手机是 root 过的，谁能读到 DataStore 谁就能读到密码——而人很爱复用密码，
 * 泄一个等于泄一串。存哈希的成本只是几十毫秒。
 */
data class WebCredentials(
    val enabled: Boolean = false,
    val username: String = "",
    /** Base64 的盐，16 字节。 */
    val salt: String = "",
    /** Base64 的 PBKDF2 派生值，32 字节。 */
    val hash: String = "",
) {
    /** 配置完整才算真的开着——缺了用户名或哈希就当没开，免得把人锁在外面。 */
    val active: Boolean get() = enabled && username.isNotBlank() && hash.isNotBlank()
}

object WebAuth {

    /**
     * 迭代次数。
     *
     * OWASP 对 PBKDF2-HMAC-SHA256 的建议是 60 万，那是给服务器的；
     * 这里跑在一台旧手机上，登录要等两三秒就没法用了。取 12 万——
     * 配合 16 字节随机盐，离线爆破一个像样的密码依然不划算，而登录感觉不到卡。
     */
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun newSalt(): String {
        val bytes = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun derive(password: String, saltBase64: String): String {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return Base64.encodeToString(factory.generateSecret(spec).encoded, Base64.NO_WRAP)
    }

    /**
     * 校验密码。
     *
     * 用[MessageDigest.isEqual]做常量时间比较，不用 `==`：
     * 字符串比较会在第一个不同的字符处返回，逐字节的耗时差理论上能被用来一位一位猜出哈希。
     * 局域网里这种时序攻击不好打，但写对的成本就是换个函数名。
     */
    fun verify(password: String, credentials: WebCredentials): Boolean {
        if (!credentials.active) return false
        return runCatching {
            val actual = derive(password, credentials.salt)
            MessageDigest.isEqual(
                actual.toByteArray(Charsets.UTF_8),
                credentials.hash.toByteArray(Charsets.UTF_8),
            )
        }.getOrElse {
            Logx.w("校验 Web 密码失败", it)
            false
        }
    }

    /** 把明文密码转成可入库的盐 + 哈希。 */
    fun buildCredentials(username: String, password: String): WebCredentials {
        val salt = newSalt()
        return WebCredentials(
            enabled = true,
            username = username.trim(),
            salt = salt,
            hash = derive(password, salt),
        )
    }
}

/**
 * 登录会话。
 *
 * 只放在内存里：进程重启后全部失效，需要重新登录。这正是想要的——
 * 服务被杀过一次，谁也说不准中间发生了什么，让人重登一次的代价很小。
 */
class SessionStore(private val ttlMs: Long = 7L * 24 * 3600 * 1000) {

    private val sessions = HashMap<String, Long>()
    private val random = SecureRandom()

    /** 同一 IP 的连续失败次数与解禁时刻。 */
    private val failures = HashMap<String, Int>()
    private val lockedUntil = HashMap<String, Long>()

    @Synchronized
    fun issue(): String {
        purge()
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        val token = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
        sessions[token] = System.currentTimeMillis() + ttlMs
        return token
    }

    @Synchronized
    fun isValid(token: String?): Boolean {
        if (token.isNullOrEmpty()) return false
        val expiry = sessions[token] ?: return false
        if (expiry < System.currentTimeMillis()) {
            sessions.remove(token)
            return false
        }
        return true
    }

    @Synchronized
    fun revoke(token: String?) {
        token?.let { sessions.remove(it) }
    }

    /**
     * 改密码、改用户名、关掉认证时调用：旧会话一律作废。
     *
     * 顺带清掉失败计数和锁定。管理员能在 App 上改凭据，本身就已经证明了身份，
     * 没道理继续把他挡在门外；反过来说，不清的话，任何人只要故意连错 5 次
     * 就能把真正的管理员锁 5 分钟——防暴破的机制反倒成了一种拒绝服务。
     */
    @Synchronized
    fun revokeAll() {
        sessions.clear()
        failures.clear()
        lockedUntil.clear()
    }

    /**
     * 暴力破解防护。
     *
     * 局域网内的攻击面不大，但密码往往很短——没有任何节流的话，
     * 一个脚本几分钟就能把常见密码表跑完。连错 5 次锁 5 分钟，
     * 对手动输错的人几乎无感，对脚本就是把速度砍到无意义。
     */
    @Synchronized
    fun isLockedOut(ip: String): Boolean {
        val until = lockedUntil[ip] ?: return false
        if (until < System.currentTimeMillis()) {
            lockedUntil.remove(ip)
            failures.remove(ip)
            return false
        }
        return true
    }

    @Synchronized
    fun recordFailure(ip: String) {
        val count = (failures[ip] ?: 0) + 1
        failures[ip] = count
        if (count >= MAX_FAILURES) {
            lockedUntil[ip] = System.currentTimeMillis() + LOCKOUT_MS
            Logx.w("Web 登录连续失败 $count 次，锁定 $ip 五分钟")
        }
    }

    @Synchronized
    fun recordSuccess(ip: String) {
        failures.remove(ip)
        lockedUntil.remove(ip)
    }

    @Synchronized
    fun lockoutRemainingMs(ip: String): Long =
        ((lockedUntil[ip] ?: 0) - System.currentTimeMillis()).coerceAtLeast(0)

    private fun purge() {
        val now = System.currentTimeMillis()
        sessions.entries.removeAll { it.value < now }
    }

    private companion object {
        const val MAX_FAILURES = 5
        const val LOCKOUT_MS = 5L * 60 * 1000
    }
}
