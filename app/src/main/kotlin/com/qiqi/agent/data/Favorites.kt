package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一条收藏。
 *
 * 存正文快照而不是「消息 id + 指针」：会话可能被改名、被分支、被删，
 * 收藏的意义是「这段内容我要留着」，跟着会话走反而会丢。
 */
@Serializable
data class Favorite(
    val id: String,
    val text: String,
    /** 来自哪条会话 / 哪个 Bot，只用于显示与「回去看看」。 */
    val sessionId: String? = null,
    val sessionTitle: String? = null,
    val authorName: String? = null,
    val at: Long = System.currentTimeMillis(),
)

class FavoritesStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "favorites.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun load(): List<Favorite> = runCatching {
        if (!file.exists()) return emptyList()
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Favorite.serializer()), file.readText())
    }.getOrElse { emptyList() }.sortedByDescending { it.at }

    fun save(list: List<Favorite>) {
        file.writeText(
            json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(Favorite.serializer()),
                list,
            ),
        )
    }

    /** 同一条内容重复收藏没有意义，先按正文去重。 */
    fun add(favorite: Favorite): List<Favorite> {
        val current = load().filterNot { it.text == favorite.text }
        val next = (listOf(favorite) + current).take(500)
        save(next)
        return next
    }

    fun remove(id: String): List<Favorite> {
        val next = load().filterNot { it.id == id }
        save(next)
        return next
    }
}
