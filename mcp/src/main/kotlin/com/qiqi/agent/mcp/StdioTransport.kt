package com.qiqi.agent.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * stdio 传输：把子进程的 stdin/stdout 当作 JSON-RPC 通道。
 *
 * 本地 MCP 服务器（npx / uvx 启动的）走这条路径。进程启动与协议握手都比较慢，
 * 所以首次请求会多等一会儿。
 */
class StdioTransport(
    private val command: List<String>,
    private val workingDir: File? = null,
    private val env: Map<String, String> = emptyMap(),
) : McpTransport {

    private val nextId = AtomicLong(1)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val pending = ConcurrentHashMap<Long, JsonObject>()

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var readerThread: Thread? = null

    @Volatile
    private var closed = false

    private fun ensureStarted() {
        if (process?.isAlive == true) return
        val builder = ProcessBuilder(command)
        workingDir?.let { builder.directory(it) }
        builder.environment().putAll(env)
        builder.redirectErrorStream(false)

        val started = try {
            builder.start()
        } catch (e: Exception) {
            throw McpException("无法启动 MCP 进程（${command.joinToString(" ")}）：${e.message}")
        }
        process = started
        writer = started.outputStream.bufferedWriter()

        // 后台读 stdout，按 id 分发到 pending
        readerThread = Thread {
            val reader: BufferedReader = started.inputStream.bufferedReader()
            try {
                while (!closed) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val message = JsonRpc.parse(line) ?: continue
                    val id = JsonRpc.idOf(message)
                    if (id != null) {
                        pending.remove(id)?.let { }
                        pending[id] = message
                    }
                    // 没有 id 的是服务端通知，本地 MCP 用不到，忽略
                }
            } catch (_: Exception) {
                // 进程退出时 readLine 会抛，正常现象
            }
        }.apply { isDaemon = true; start() }
    }

    override suspend fun request(method: String, params: JsonObject?): JsonObject =
        withContext(Dispatchers.IO) {
            ensureStarted()
            val id = nextId.getAndIncrement()
            writeLine(JsonRpc.request(id, method, params))

            // 轮询等待响应，最多 60 秒
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline) {
                pending.remove(id)?.let { return@withContext JsonRpc.resultOrThrow(it).jsonObject }
                if (process?.isAlive != true) {
                    throw McpException("MCP 进程已退出（退出码 ${process?.exitValue()}）")
                }
                Thread.sleep(20)
            }
            throw McpException("MCP 请求超时：$method")
        }

    override suspend fun notify(method: String, params: JsonObject?) {
        withContext(Dispatchers.IO) {
            ensureStarted()
            writeLine(JsonRpc.notification(method, params))
        }
    }

    private fun writeLine(text: String) {
        val out = writer ?: throw McpException("MCP 进程未启动")
        synchronized(this) {
            out.write(text)
            out.newLine()
            out.flush()
        }
    }

    override suspend fun close() {
        closed = true
        runCatching { writer?.close() }
        runCatching { process?.destroy() }
        process = null
        writer = null
    }
}
