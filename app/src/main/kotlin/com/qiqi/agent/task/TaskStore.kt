package com.qiqi.agent.task

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** 定时任务的持久化。整份配置一个文件，量小且总是整体读取。 */
class TaskStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "tasks.json"))

    private val mutex = locks.computeIfAbsent(file.absoluteFile.toPath().normalize().toString()) { Mutex() }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun list(): List<ScheduledTask> = withContext(Dispatchers.IO) {
        mutex.withLock { read() }
    }

    suspend fun find(id: String): ScheduledTask? = list().firstOrNull { it.id == id }

    suspend fun save(task: ScheduledTask) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = read()
            write(all.filterNot { it.id == task.id } + task)
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock { write(read().filterNot { it.id == id }) }
    }

    /** 记录一次运行结果，同时追加到历史（只留最近 [MAX_RUNS] 条）。 */
    suspend fun recordRun(
        id: String,
        run: TaskRun,
        disableAfterRun: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = read()
            val target = all.firstOrNull { it.id == id } ?: return@withLock false
            val disable = disableAfterRun && target.trigger == TaskTrigger.ONCE
            write(
                all.map {
                    if (it.id == id) {
                        it.copy(
                            lastRun = run,
                            runs = (it.runs + run).takeLast(MAX_RUNS),
                            enabled = if (disable) false else it.enabled,
                        )
                    } else {
                        it
                    }
                },
            )
            disable
        }
    }

    private fun read(): List<ScheduledTask> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ScheduledTask.serializer()), file.readText())
        }.getOrElse { emptyList() }
    }

    private fun write(all: List<ScheduledTask>) {
        file.writeText(
            json.encodeToString(ListSerializer(ScheduledTask.serializer()), all),
        )
    }

    companion object {
        const val MAX_RUNS = 20

        private val locks = ConcurrentHashMap<String, Mutex>()
    }
}
