package com.qiqi.agent.browser

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** 一条书签。 */
@Serializable
data class Bookmark(
    val url: String,
    val title: String,
    val createdAt: Long = 0L,
)

/** 一条浏览记录。 */
@Serializable
data class HistoryEntry(
    val url: String,
    val title: String,
    val visitedAt: Long = 0L,
)

/** 书签的持久化。整份列表一个文件，量小且总是整体读取。 */
class BookmarkStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "bookmarks.json"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val serializer = ListSerializer(Bookmark.serializer())

    suspend fun list(): List<Bookmark> = withContext(Dispatchers.IO) { read() }

    /** 同一个地址只留一条，新加的排最前。 */
    suspend fun add(bookmark: Bookmark): List<Bookmark> = withContext(Dispatchers.IO) {
        val updated = listOf(bookmark) + read().filterNot { it.url == bookmark.url }
        write(updated)
        updated
    }

    suspend fun remove(url: String): List<Bookmark> = withContext(Dispatchers.IO) {
        val updated = read().filterNot { it.url == url }
        write(updated)
        updated
    }

    private fun read(): List<Bookmark> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrElse { emptyList() }
    }

    private fun write(list: List<Bookmark>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(serializer, list))
        }
    }
}

/** 浏览记录的持久化。同一个地址只留最新一条，最多 [MAX_ENTRIES] 条。 */
class HistoryStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "history.json"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val serializer = ListSerializer(HistoryEntry.serializer())

    suspend fun list(): List<HistoryEntry> = withContext(Dispatchers.IO) { read() }

    suspend fun record(url: String, title: String): List<HistoryEntry> =
        withContext(Dispatchers.IO) {
            val entry = HistoryEntry(
                url = url,
                title = title.ifBlank { url },
                visitedAt = System.currentTimeMillis(),
            )
            val updated = (listOf(entry) + read().filterNot { it.url == url }).take(MAX_ENTRIES)
            write(updated)
            updated
        }

    suspend fun remove(url: String): List<HistoryEntry> = withContext(Dispatchers.IO) {
        val updated = read().filterNot { it.url == url }
        write(updated)
        updated
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { file.delete() }
        Unit
    }

    private fun read(): List<HistoryEntry> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrElse { emptyList() }
    }

    private fun write(list: List<HistoryEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(serializer, list))
        }
    }

    private companion object {
        const val MAX_ENTRIES = 500
    }
}
