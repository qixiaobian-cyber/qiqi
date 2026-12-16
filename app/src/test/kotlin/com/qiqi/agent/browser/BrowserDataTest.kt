package com.qiqi.agent.browser

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.seconds

class BrowserDataTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun bookmarkStore() = BookmarkStore(temp.newFile("bookmarks.json"))

    private fun historyStore() = HistoryStore(temp.newFile("history.json"))

    @Test
    fun `书签按添加顺序倒序排列`() = runTest {
        val store = bookmarkStore()
        store.add(Bookmark("https://a.com", "A"))
        val list = store.add(Bookmark("https://b.com", "B"))
        assertEquals(listOf("https://b.com", "https://a.com"), list.map { it.url })
    }

    @Test
    fun `同一地址重复收藏只留一条`() = runTest {
        val store = bookmarkStore()
        store.add(Bookmark("https://a.com", "旧标题"))
        val list = store.add(Bookmark("https://a.com", "新标题"))
        assertEquals(1, list.size)
        assertEquals("新标题", list.first().title)
    }

    @Test
    fun `删除书签`() = runTest {
        val store = bookmarkStore()
        store.add(Bookmark("https://a.com", "A"))
        store.add(Bookmark("https://b.com", "B"))
        val list = store.remove("https://a.com")
        assertEquals(listOf("https://b.com"), list.map { it.url })
        assertEquals(listOf("https://b.com"), store.list().map { it.url })
    }

    @Test
    fun `没有文件时读到空列表`() = runTest {
        assertEquals(emptyList<Bookmark>(), bookmarkStore().list())
        assertEquals(emptyList<HistoryEntry>(), historyStore().list())
    }

    @Test
    fun `文件损坏时读到空列表`() = runTest {
        val file = temp.newFile("bookmarks.json").apply { writeText("不是 JSON") }
        assertEquals(emptyList<Bookmark>(), BookmarkStore(file).list())
    }

    @Test
    fun `同一地址的浏览记录只留最新一条`() = runTest {
        val store = historyStore()
        store.record("https://a.com", "旧标题")
        val list = store.record("https://a.com", "新标题")
        assertEquals(1, list.size)
        assertEquals("新标题", list.first().title)
    }

    // 510 次逐条重写整个 JSON，低性能环境（容器/PRoot）下会超过 runTest 默认的 60 秒上限
    @Test
    fun `浏览记录最多保留五百条`() = runTest(timeout = 300.seconds) {
        val store = historyStore()
        repeat(510) { index -> store.record("https://site$index.com", "第 $index 页") }
        val list = store.list()
        assertEquals(500, list.size)
        assertEquals("https://site509.com", list.first().url)
    }

    @Test
    fun `标题为空时用网址代替`() = runTest {
        val list = historyStore().record("https://a.com", "")
        assertEquals("https://a.com", list.first().title)
    }

    @Test
    fun `清空浏览记录`() = runTest {
        val store = historyStore()
        store.record("https://a.com", "A")
        store.clear()
        assertTrue(store.list().isEmpty())
    }
}
