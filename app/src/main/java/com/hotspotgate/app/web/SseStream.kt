package com.hotspotgate.app.web

import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.hotspot.HotspotManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * SSE（Server-Sent Events）实时推送。
 *
 * 之所以不用 WebSocket：这里是纯单向下推，SSE 用普通 HTTP chunked 就够了，
 * 浏览器端 `EventSource` 还自带断线重连，比自己维护 WS 心跳省事得多。
 *
 * NanoHTTPD 没有 SSE 支持，这里用一对管道把协程里生成的事件喂给 chunked 响应：
 * 客户端断开时管道写入抛 IOException，正好用来终止推送协程。
 */
class SseStream(private val scope: CoroutineScope) {

    private val activeClients = AtomicInteger(0)

    /** 当前有几个页面正在接收推送。 */
    fun clientCount(): Int = activeClients.get()

    /**
     * 新建一条推送流。
     *
     * @param intervalMs 推送间隔，跟采样节奏对齐
     * @return 给 NanoHTTPD 的 chunked 响应体
     */
    fun open(intervalMs: Long): InputStream {
        val input = PipedInputStream(BUFFER_SIZE)
        val output = PipedOutputStream(input)

        var job: Job? = null
        job = scope.launch {
            activeClients.incrementAndGet()
            Logx.d("SSE 客户端接入，当前 ${activeClients.get()} 个")

            try {
                // 先推一帧当前状态，页面不用等第一个间隔就能出内容
                writeEvent(output, StateJson.encode(HotspotManager.snapshot()))

                while (isActive) {
                    delay(intervalMs.coerceIn(1_000L, 10_000L))
                    writeEvent(output, StateJson.encode(HotspotManager.snapshot()))
                }
            } catch (_: IOException) {
                // 客户端关掉了页面，正常路径
            } catch (e: Exception) {
                Logx.d("SSE 推送结束：${e.message}")
            } finally {
                runCatching { output.close() }
                activeClients.decrementAndGet()
                job?.cancel()
            }
        }

        return input
    }

    private fun writeEvent(output: PipedOutputStream, payload: String) {
        // SSE 帧格式：data 行 + 空行结尾；payload 里不会有换行，JSON 是单行的
        output.write("data: $payload\n\n".toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private companion object {
        /** 管道缓冲区。一帧状态 JSON 通常几 KB，留足余量避免写阻塞。 */
        const val BUFFER_SIZE = 64 * 1024
    }
}
