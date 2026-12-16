package com.qiqi.agent.task

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** 定时任务的持久化。整份配置一个文件，量小且总是整体读取。 */
class TaskStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "tasks.json"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun list(): List<ScheduledTask> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString(ListSerializer(ScheduledTask.serializer()), file.readText())
        }.getOrElse { emptyList() }
    }

    suspend fun find(id: String): ScheduledTask? = list().firstOrNull { it.id == id }

    suspend fun save(task: ScheduledTask) = withContext(Dispatchers.IO) {
        val all = list()
        write(all.filterNot { it.id == task.id } + task)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        write(list().filterNot { it.id == id })
    }

    /** 记录一次运行结果，同时追加到历史（只留最近 [MAX_RUNS] 条）。 */
    suspend fun recordRun(id: String, run: TaskRun) = withContext(Dispatchers.IO) {
        val all = list()
        val target = all.firstOrNull { it.id == id } ?: return@withContext
        write(
            all.map {
                if (it.id == id) {
                    it.copy(lastRun = run, runs = (it.runs + run).takeLast(MAX_RUNS))
                } else {
                    it
                }
            },
        )
    }

    private fun write(all: List<ScheduledTask>) {
        file.writeText(
            json.encodeToString(ListSerializer(ScheduledTask.serializer()), all),
        )
    }

    companion object {
        const val MAX_RUNS = 20
    }
}
