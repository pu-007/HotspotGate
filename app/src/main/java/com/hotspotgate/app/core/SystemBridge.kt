package com.hotspotgate.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** 桥接调用的结果。[Ok.value] 是子命令回读到的值，可能为空串。 */
sealed interface BridgeResult {
    data class Ok(val value: String) : BridgeResult
    data class Err(val reason: String) : BridgeResult
}

/**
 * 调用 root 侧的 telephony 桥。
 *
 * 有些事情 shell 做不到：切默认数据卡、开关某一张卡的移动数据，`cmd phone` 里都没有对应
 * 子命令，`svc data` 又只认默认数据卡。而 `settings put global` 写的只是持久化镜像，
 * 系统内存里的状态根本不看它——写完回读还一致，于是调用方会拿到一个假的「成功」。
 *
 * 真正管用的只有 binder。App 进程没权限，root 进程有，所以把调用逻辑单独编译成一个
 * 小 dex（见 `src/systemBridge`），用 `app_process` 以 root 跑起来。
 *
 * dex 随 apk 一起发布，每个进程周期释放一次到私有目录——覆盖写，省得升级后还在跑旧的。
 */
object SystemBridge {

    private const val ASSET_NAME = "system-bridge.dex"
    private const val MAIN_CLASS = "com.hotspotgate.app.bridge.SystemBridge"

    @Volatile
    private var appContext: Context? = null

    private val mutex = Mutex()

    /** 已释放好的 dex 路径；null 表示这个进程还没释放过。 */
    private var dexPath: String? = null

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    /** 当前应用包名，作为 binder 调用的 callingPackage 报上去。 */
    val callingPackage: String get() = appContext?.packageName ?: "com.android.shell"

    /**
     * 跑一条桥接子命令。
     *
     * 失败一律如实回传原因，绝不吞掉——这套东西存在的意义就是不再假装成功。
     */
    suspend fun run(vararg args: String, timeoutMs: Long = 20_000): BridgeResult {
        val dex = ensureDex() ?: return BridgeResult.Err("桥接组件释放失败")

        val command = buildString {
            append("CLASSPATH=").append(dex.shellQuote())
            append(" app_process / ").append(MAIN_CLASS)
            args.forEach { append(' ').append(it.shellQuote()) }
            append(" 2>&1")
        }

        val result = RootShell.slow.exec(command, timeoutMs = timeoutMs)
        // app_process 起不来时 stdout 是空的，得给个能看懂的说法
        val line = result.stdout.lastOrNull { it.isNotBlank() }?.trim()
            ?: return BridgeResult.Err("桥接进程没有任何输出（root 是否可用？）")

        return when {
            line.startsWith("OK") -> BridgeResult.Ok(line.removePrefix("OK").trim())
            line.startsWith("ERR") -> BridgeResult.Err(line.removePrefix("ERR").trim())
            else -> BridgeResult.Err(line.take(120))
        }
    }

    private suspend fun ensureDex(): String? = mutex.withLock {
        dexPath?.let { return@withLock it }

        val context = appContext ?: run {
            Logx.w("SystemBridge 还没 attach，拿不到 Context")
            return@withLock null
        }

        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(context.filesDir, "bridge").apply { mkdirs() }
                    .resolve(ASSET_NAME)
                context.assets.open(ASSET_NAME).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                // app_process 是以 root 读它的，得让别的 uid 也读得到
                target.setReadable(true, false)
                target.absolutePath.also {
                    dexPath = it
                    Logx.d("桥接组件已就绪：$it")
                }
            }.getOrElse {
                Logx.w("释放桥接组件失败", it)
                null
            }
        }
    }
}
