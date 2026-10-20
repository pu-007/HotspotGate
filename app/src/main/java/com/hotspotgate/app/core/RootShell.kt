package com.hotspotgate.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/** 一次 shell 调用的结果。[code] 为 -1 表示 shell 不可用或执行超时。 */
data class ShellResult(
    val code: Int,
    val stdout: List<String>,
) {
    val ok: Boolean get() = code == 0
    val text: String get() = stdout.joinToString("\n")
    fun firstLine(): String? = stdout.firstOrNull { it.isNotBlank() }?.trim()
}

/**
 * 常驻 root shell。
 *
 * 保持长期存活的 `su` 子进程，避免每条命令都重新 fork（Magisk 每次 fork 都要走一遍鉴权，很慢）。
 * 命令写入 stdin，用哨兵行标记输出结束并顺带回传退出码。
 *
 * 一共两条通道：
 * - 默认通道（[exec]）给热点采样用：读网卡计数、邻居表、iptables，单条几十毫秒；
 * - [slow] 给 dumpsys、app_process 这类动辄几百毫秒到几秒的命令用。
 *
 * 以前只有一条，SIM 那几次 dumpsys 排在前面，热点采样就得干等，
 * 标称三秒一轮实际要七秒，网速读数和设备列表都跟着发钝。分开之后谁也不堵谁。
 *
 * Magisk 30 起 `su` 不一定在 PATH 上（会落在 /debug_ramdisk 之类的位置），所以这里逐个尝试候选路径。
 */
object RootShell {

    private const val SENTINEL = "__HSG_DONE__"
    private const val DEFAULT_TIMEOUT_MS = 15_000L

    /** 按可能性排序的 su 候选路径。 */
    private val SU_CANDIDATES = listOf(
        "su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
        "/debug_ramdisk/magisk/su",
        "/vendor/bin/su",
        "/odm/bin/su",
    )

    private val primary = Session("primary")

    /** 慢命令专用通道，见类注释。 */
    val slow = Session("slow")

    /** 已确认可用的 su 路径；null 表示尚未探测成功。两条通道共用。 */
    @Volatile
    var suPath: String? = null
        private set

    /** 最近一次探测 root 的结果，供 UI 快速读取。 */
    @Volatile
    var lastKnownRootAvailable: Boolean = false
        private set

    /** root 不可用时的可读原因，用于在界面上给出明确提示。 */
    @Volatile
    var lastFailureReason: String? = null
        private set

    /**
     * 拿不到 root 时的退避截止时间。两条通道共用一份：
     * 拿不到就是拿不到，没理由让第二条通道再去骚扰 Magisk 一遍。
     *
     * 没有这个的话，几秒一轮的状态轮询会不停地 exec su，Magisk 会把授权框
     * 一遍遍怼到用户脸上。拿不到就先歇一会儿，用户点「重试」时再立刻试。
     */
    @Volatile
    private var retryNotBefore = 0L
    @Volatile
    private var retryBackoffMs = INITIAL_BACKOFF_MS

    /**
     * 探测 root 是否可用（会在必要时建立常驻 shell）。
     *
     * @param force 用户主动点「重试」时传 true，跳过退避
     */
    suspend fun isAvailable(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (force) resetBackoff()
        val result = exec("id -u")
        val uid = result.firstLine()
        val available = result.ok && uid == "0"
        lastKnownRootAvailable = available
        if (!available && lastFailureReason == null) {
            lastFailureReason = "su 已启动但未取得 root（返回 uid=$uid）"
        }
        available
    }

    /** 当前是否处于退避期内——处于退避期时不该再发起任何 root 命令。 */
    fun isBackingOff(): Boolean =
        !lastKnownRootAvailable && System.currentTimeMillis() < retryNotBefore

    private fun resetBackoff() {
        retryNotBefore = 0L
        retryBackoffMs = INITIAL_BACKOFF_MS
    }

    /**
     * 在默认通道上执行一条命令并等待结束。
     *
     * 命令中的 stderr 默认被丢弃，需要时自行在命令里写 `2>&1`。
     */
    suspend fun exec(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ShellResult =
        primary.exec(command, timeoutMs)

    /** 释放两条常驻 shell（例如服务停止时）。 */
    suspend fun shutdown() {
        primary.shutdown()
        slow.shutdown()
    }

    /** 一条常驻 su 会话。同一条会话里的命令严格串行。 */
    class Session internal constructor(private val name: String) {

        private val mutex = Mutex()
        private var process: Process? = null
        private var stdin: BufferedWriter? = null
        private var stdout: BufferedReader? = null

        suspend fun exec(command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ShellResult =
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    val result = withTimeoutOrNull(timeoutMs) { runLocked(command) }
                    if (result == null) {
                        // 超时说明这个 shell 已经卡住，直接丢弃重建，避免后续命令读到错位的输出。
                        Logx.w("[$name] 命令超时，重建 root shell: $command")
                        closeLocked()
                        ShellResult(-1, emptyList())
                    } else {
                        result
                    }
                }
            }

        suspend fun shutdown() = mutex.withLock { closeLocked() }

        private fun runLocked(command: String): ShellResult {
            if (!ensureShell()) return ShellResult(-1, emptyList())
            return sendLocked(command)
        }

        /** 往已经活着的 shell 里送一条命令，读到哨兵为止。 */
        private fun sendLocked(command: String): ShellResult {
            val writer = stdin ?: return ShellResult(-1, emptyList())
            val reader = stdout ?: return ShellResult(-1, emptyList())

            return try {
                writer.write(command)
                writer.newLine()
                // 单独一行回显哨兵与退出码，确保 $? 取到的是上一条命令的结果。
                writer.write("echo $SENTINEL:\$?")
                writer.newLine()
                writer.flush()

                val lines = ArrayList<String>()
                var code = -1
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.startsWith(SENTINEL)) {
                        code = line.substringAfter(':').trim().toIntOrNull() ?: -1
                        break
                    }
                    lines.add(line)
                }
                ShellResult(code, lines)
            } catch (e: Exception) {
                Logx.w("[$name] root shell 执行失败: $command", e)
                closeLocked()
                ShellResult(-1, emptyList())
            }
        }

        /** 确保常驻 shell 存活，必要时新建。 */
        private fun ensureShell(): Boolean {
            process?.let { if (it.isAlive) return true }
            closeLocked()

            // 上次失败后还没到重试时间，直接放弃，别再去骚扰 Magisk。
            if (System.currentTimeMillis() < retryNotBefore) return false

            val candidates = suPath?.let { listOf(it) } ?: SU_CANDIDATES
            for (candidate in candidates) {
                if (candidate.startsWith("/") && !File(candidate).exists()) continue
                if (tryStart(candidate)) {
                    suPath = candidate
                    lastFailureReason = null
                    lastKnownRootAvailable = true
                    resetBackoff()
                    return true
                }
            }
            // 记住的路径失效了，下次从完整候选列表重新探测。
            suPath = null
            lastKnownRootAvailable = false
            if (lastFailureReason == null) {
                lastFailureReason = "未找到可用的 su（设备未 root，或 Magisk 未授权本应用）"
            }
            retryNotBefore = System.currentTimeMillis() + retryBackoffMs
            retryBackoffMs = (retryBackoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
            return false
        }

        private fun tryStart(path: String): Boolean {
            return try {
                val proc = ProcessBuilder(path).apply { environment()["PATH"] = SYSTEM_PATH }.start()
                val writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
                val reader = BufferedReader(InputStreamReader(proc.inputStream))

                // stderr 必须持续排空，否则管道写满会让子进程阻塞。
                Thread {
                    runCatching {
                        proc.errorStream.bufferedReader().forEachLine { Logx.d("[$name] su stderr: $it") }
                    }
                }.apply { isDaemon = true }.start()

                // 握手：确认这个 su 真的给了 root，而不是卡在授权框或直接退出。
                writer.write("echo $SENTINEL:\$(id -u)")
                writer.newLine()
                writer.flush()

                var uid: String? = null
                val deadline = System.currentTimeMillis() + 20_000
                while (System.currentTimeMillis() < deadline) {
                    if (!proc.isAlive && !reader.ready()) break
                    if (!reader.ready()) {
                        Thread.sleep(50)
                        continue
                    }
                    val line = reader.readLine() ?: break
                    if (line.startsWith(SENTINEL)) {
                        uid = line.substringAfter(':').trim()
                        break
                    }
                }

                if (uid == "0") {
                    process = proc
                    stdin = writer
                    stdout = reader
                    sendLocked(PRELUDE)
                    Logx.i("[$name] root shell 就绪: $path")
                    true
                } else {
                    if (uid != null) lastFailureReason = "su 未授予 root（uid=$uid）"
                    runCatching { proc.destroyForcibly() }
                    false
                }
            } catch (e: Exception) {
                Logx.d("[$name] su 候选路径不可用: $path (${e.message})")
                false
            }
        }

        private fun closeLocked() {
            runCatching { stdin?.close() }
            runCatching { stdout?.close() }
            runCatching { process?.destroyForcibly() }
            stdin = null
            stdout = null
            process = null
        }
    }

    /**
     * 每条会话起来后先定义的辅助函数，之后的命令都能直接用。
     *
     * `hg_ipt`：包一层 iptables / ip6tables。这台机器上它们偶尔不是等锁，
     * 而是直接报 `Connection refused`（跟 netd 抢 xtables 的时候），隔一下再试就好。
     * 用法跟原命令一样：`hg_ipt iptables -w -t nat -S PREROUTING`，输出和退出码原样透传。
     */
    private val PRELUDE = """
        hg_ipt() {
          _hg_n=0
          while :; do
            _hg_out=${'$'}("${'$'}@" 2>&1); _hg_rc=${'$'}?
            case "${'$'}_hg_out" in
              *"Connection refused"*|*"Resource temporarily unavailable"*)
                _hg_n=${'$'}((_hg_n + 1)); [ ${'$'}_hg_n -ge 6 ] && break; sleep 0.25 ;;
              *) break ;;
            esac
          done
          [ -n "${'$'}_hg_out" ] && printf '%s\n' "${'$'}_hg_out"
          return ${'$'}_hg_rc
        }
    """.trimIndent()

    private const val SYSTEM_PATH =
        "/sbin:/system/sbin:/system/bin:/system/xbin:/vendor/bin:/odm/bin:/product/bin:/apex/com.android.runtime/bin"

    /** 首次拿不到 root 后等这么久再试，之后翻倍。 */
    private const val INITIAL_BACKOFF_MS = 30_000L
    private const val MAX_BACKOFF_MS = 5 * 60_000L
}

/** 把字符串安全地包成单引号形式的 shell 参数。 */
fun String.shellQuote(): String = "'" + replace("'", "'\\''") + "'"
