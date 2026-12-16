package com.qiqi.agent.history

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.qiqi.agent.data.StoredSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 历史消息的检索索引。
 *
 * 以前 search_history 是直接把会话 JSON 读进内存逐条扫，但会话索引本身不带正文
 * （[com.qiqi.agent.data.SessionStore] 为了列表页性能把 messages 剔掉了），
 * 结果是这个工具永远搜不到东西。改成落一份独立的 SQLite 索引：
 * 会话保存时同步增量更新，搜索走 SQL。
 *
 * 为什么不用 FTS：中文没有词边界，FTS 的分词会把整句当成一个词，子串匹配不到；
 * 归一化小写后走 LIKE，中英文行为一致。
 */
class HistoryIndex(context: Context) {

    private val helper = object : SQLiteOpenHelper(
        context.applicationContext,
        "history.db",
        null,
        VERSION,
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id TEXT NOT NULL,
                    session_title TEXT NOT NULL,
                    bot_id TEXT,
                    role TEXT NOT NULL,
                    text TEXT NOT NULL,
                    lower_text TEXT NOT NULL,
                    at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_messages_session ON messages(session_id)")
            db.execSQL("CREATE INDEX idx_messages_bot ON messages(bot_id, at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // 索引是可再生的派生数据，重建比写迁移便宜
            db.execSQL("DROP TABLE IF EXISTS messages")
            onCreate(db)
        }
    }

    data class Hit(
        val sessionId: String,
        val sessionTitle: String,
        val role: String,
        val text: String,
        val at: Long,
    )

    /**
     * 用一份会话重建它的索引行。
     *
     * 整段替换而不是增量比对：一次保存最多几百条消息，删了重写的成本远低于
     * 维护「哪条是哪条」的映射，也不会因为中途失败留下半套数据。
     */
    suspend fun indexSession(session: StoredSession) = withContext(Dispatchers.IO) {
        runCatching {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                db.delete("messages", "session_id = ?", arrayOf(session.id))
                session.messages.forEach { message ->
                    if (message.role == "system") return@forEach
                    val text = message.parts.mapNotNull { it.text }.joinToString("").trim()
                    if (text.isEmpty()) return@forEach
                    val values = ContentValues().apply {
                        put("session_id", session.id)
                        put("session_title", session.title)
                        put("bot_id", session.botId)
                        put("role", message.role)
                        put("text", text)
                        put("lower_text", HistorySearch.normalize(text))
                        put("at", if (message.at > 0) message.at else session.updatedAt)
                    }
                    db.insert("messages", null, values)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    suspend fun removeSession(sessionId: String) = withContext(Dispatchers.IO) {
        runCatching {
            helper.writableDatabase.delete("messages", "session_id = ?", arrayOf(sessionId))
        }
        Unit
    }

    /**
     * 按关键词搜索，最近的消息优先。
     *
     * [botId] 为 null 时只搜没有归属的会话（七七自身的对话）；别的 Bot 说过的话
     * 不该被它看见，所以这里是精确相等而不是「null 表示全部」。
     */
    suspend fun search(query: String, botId: String?, limit: Int): List<Hit> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            runCatching {
                val db = helper.readableDatabase
                val selection = StringBuilder("lower_text LIKE ? ESCAPE '\\'")
                val args = mutableListOf(HistorySearch.likePattern(query))
                if (botId == null) {
                    selection.append(" AND bot_id IS NULL")
                } else {
                    selection.append(" AND bot_id = ?")
                    args += botId
                }
                args += limit.toString()
                val rows = mutableListOf<Hit>()
                db.rawQuery(
                    "SELECT session_id, session_title, role, text, at FROM messages" +
                        " WHERE $selection ORDER BY at DESC LIMIT ?",
                    args.toTypedArray(),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        rows += Hit(
                            sessionId = cursor.getString(0),
                            sessionTitle = cursor.getString(1),
                            role = cursor.getString(2),
                            text = cursor.getString(3),
                            at = cursor.getLong(4),
                        )
                    }
                }
                rows
            }.getOrElse { emptyList() }
        }

    /**
     * 索引为空而磁盘上有会话时补建一遍。
     *
     * 升级上来的老用户、或删库重装的情况都靠这里兜住；已经有数据就什么都不做，
     * 否则每次启动都要把所有会话重扫一遍。
     */
    suspend fun ensureIndexed(loadAll: suspend () -> List<StoredSession>) = withContext(Dispatchers.IO) {
        val empty = runCatching {
            helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use {
                !it.moveToFirst() || it.getInt(0) == 0
            }
        }.getOrElse { false }
        if (!empty) return@withContext
        loadAll().forEach { session -> indexSession(session) }
    }

    private companion object {
        const val VERSION = 1
    }
}
