package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BotStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = BotStore(temp.newFile("bots.json"))

    private fun bot(id: String, name: String = id) = Bot(id = id, name = name)

    @Test
    fun `文件不存在时是空状态`() {
        val state = BotStore(temp.newFolder("empty").resolve("bots.json")).load()
        assertNull(state.activeId)
        assertTrue(state.bots.isEmpty())
    }

    @Test
    fun `坏 JSON 回退成空状态`() {
        val file = temp.newFile("bad.json")
        file.writeText("{ 这不是 json")
        val state = BotStore(file).load()
        assertTrue(state.bots.isEmpty())
    }

    @Test
    fun `新建的 Bot 排在最前`() {
        val store = store()
        store.upsert(bot("a"))
        val state = store.upsert(bot("b"))
        assertEquals(listOf("b", "a"), state.bots.map { it.id })
    }

    @Test
    fun `同 id 覆盖不新增`() {
        val store = store()
        store.upsert(bot("a", "旧名字"))
        val state = store.upsert(bot("a", "新名字"))
        assertEquals(1, state.bots.size)
        assertEquals("新名字", state.bots.first().name)
    }

    @Test
    fun `激活会记下当前 Bot`() {
        val store = store()
        store.upsert(bot("a"))
        store.upsert(bot("b"))
        val state = store.activate("a")
        assertEquals("a", state.activeId)
    }

    @Test
    fun `激活不存在的 id 会清空选择`() {
        val store = store()
        store.upsert(bot("a"))
        store.activate("a")
        val state = store.activate("missing")
        assertNull(state.activeId)
    }

    @Test
    fun `删除当前 Bot 会清空选择`() {
        val store = store()
        store.upsert(bot("a"))
        store.upsert(bot("b"))
        store.activate("a")
        val state = store.delete("a")
        assertNull(state.activeId)
        assertEquals(listOf("b"), state.bots.map { it.id })
    }

    @Test
    fun `删除其他 Bot 不影响当前选择`() {
        val store = store()
        store.upsert(bot("a"))
        store.upsert(bot("b"))
        store.activate("a")
        val state = store.delete("b")
        assertEquals("a", state.activeId)
    }

    @Test
    fun `没有简介时签名给占位`() {
        assertEquals("还没有签名", bot("a").signature)
        assertEquals("会写代码", Bot(id = "a", intro = "会写代码").signature)
    }

    @Test
    fun `小图不缩、大图按需降采样`() {
        assertEquals(1, BotAvatars.sampleSize(512, 512, 512))
        assertEquals(2, BotAvatars.sampleSize(600, 400, 512))
        assertEquals(8, BotAvatars.sampleSize(4000, 3000, 512))
    }

    @Test
    fun `新建的排在最前，同 id 的原地替换`() {
        val store = store()
        store.upsert(bot("a"))
        store.upsert(bot("b"))
        val state = store.upsert(bot("a", name = "改了名"))
        assertEquals(listOf("b", "a"), state.bots.map { it.id })
        assertEquals("改了名", state.bots.first { it.id == "a" }.name)
    }

    @Test
    fun `旧 bots json 反序列化后新字段取默认值`() {
        val file = temp.newFile("legacy.json")
        file.writeText(
            """{"activeId":"a","bots":[{"id":"a","name":"旧 Bot","systemPrompt":"你是七七"}]}"""
        )
        val state = BotStore(file).load()
        val old = state.bots.single()
        assertTrue(old.evolveEnabled)
        assertTrue(old.memoryEnabled)
        assertEquals(BotEvolve.EVERY_DEFAULT, old.evolveEvery)
        assertEquals(BotEvolve.HOURS_DEFAULT, old.evolveHours)
        assertTrue(old.useGlobalMcp)
        assertTrue(old.useGlobalSkills)
        assertTrue(old.tools.isEmpty())
        assertEquals(11, old.enabledToolCount)
    }

    @Test
    fun `默认开启十一个工具，日历、屏幕使用时间与手机控制默认关`() {
        val fresh = bot("a")
        assertEquals(14, BotTools.ALL.size)
        assertEquals(11, fresh.enabledToolCount)
        assertTrue(fresh.toolEnabled(BotTools.WEB_SEARCH))
        assertTrue(fresh.toolEnabled(BotTools.WEB_FETCH))
        assertTrue(fresh.toolEnabled(BotTools.READ_FILE))
        assertTrue(fresh.toolEnabled(BotTools.WRITE_FILE))
        assertTrue(fresh.toolEnabled(BotTools.EDIT_FILE))
        assertTrue(fresh.toolEnabled(BotTools.GREP))
        assertTrue(fresh.toolEnabled(BotTools.LIST_DIR))
        assertTrue(fresh.toolEnabled(BotTools.SHELL))
        assertTrue(fresh.toolEnabled(BotTools.BROWSER))
        assertTrue(fresh.toolEnabled(BotTools.SCHEDULE))
        assertTrue(fresh.toolEnabled(BotTools.APP_SETTINGS))
        assertTrue(!fresh.toolEnabled(BotTools.CALENDAR))
        assertTrue(!fresh.toolEnabled(BotTools.SCREEN_TIME))
        assertTrue(!fresh.toolEnabled(BotTools.DEVICE))
    }

    @Test
    fun `显式关掉的工具优先于默认值`() {
        val bot = bot("a").copy(tools = mapOf(BotTools.WEB_SEARCH to false))
        assertTrue(!bot.toolEnabled(BotTools.WEB_SEARCH))
        assertEquals(10, bot.enabledToolCount)
    }

    @Test
    fun `进化轮数与间隔会被夹到合法区间`() {
        assertEquals(1, BotEvolve.clampEvery(0))
        assertEquals(50, BotEvolve.clampEvery(999))
        assertEquals(10, BotEvolve.clampEvery(10))
        assertEquals(0, BotEvolve.clampHours(-3))
        assertEquals(168, BotEvolve.clampHours(1000))
    }

    @Test
    fun `轮数没攒够不触发进化`() {
        val bot = bot("a").copy(evolveEvery = 10, repliesSinceEvolve = 9)
        assertTrue(!BotEvolve.due(bot, now = 1_000_000_000L))
    }

    @Test
    fun `关掉进化后即使攒够了也不跑`() {
        val bot = bot("a").copy(evolveEvery = 3, repliesSinceEvolve = 5, evolveEnabled = false)
        assertTrue(!BotEvolve.due(bot, now = 1_000_000_000L))
    }

    @Test
    fun `没跑过进化时攒够就立即触发`() {
        val bot = bot("a").copy(evolveEvery = 3, repliesSinceEvolve = 3, lastEvolveAt = 0L)
        assertTrue(BotEvolve.due(bot, now = 1_000_000_000L))
    }

    @Test
    fun `间隔没到不触发，到了就触发`() {
        val now = 100 * 3_600_000L
        val bot = bot("a").copy(
            evolveEvery = 3,
            repliesSinceEvolve = 3,
            evolveHours = 8,
            lastEvolveAt = now - 7 * 3_600_000L,
        )
        assertTrue(!BotEvolve.due(bot, now))
        assertTrue(BotEvolve.due(bot.copy(lastEvolveAt = now - 8 * 3_600_000L), now))
    }

    @Test
    fun `间隔为零表示不限时间`() {
        val bot = bot("a").copy(
            evolveEvery = 3,
            repliesSinceEvolve = 3,
            evolveHours = 0,
            lastEvolveAt = 1_000L,
        )
        assertTrue(BotEvolve.due(bot, now = 2_000L))
    }

    @Test
    fun `默认 Bot 是七七，头像图和提示词都带上了`() {
        val default = BotDefaults.create(avatarImage = "/tmp/qiqi.jpg")
        assertEquals("qiqi", default.id)
        assertEquals("七七", default.name)
        assertEquals("/tmp/qiqi.jpg", default.avatarImage)
        assertTrue(default.systemPrompt.startsWith("你是运行在 七七 中的 Agent"))
        assertTrue(default.systemPrompt.endsWith("{{device_info}}"))
        assertTrue(default.systemPrompt.contains("不要假装调用了工具"))
        assertTrue(BotTools.defaultOn(BotTools.READ_FILE))
    }

    @Test
    fun `首次启动补默认 Bot 并选中它`() {
        val store = store()
        val state = store.ensureDefault(BotDefaults.create(avatarImage = null))
        assertEquals("qiqi", state.activeId)
        assertEquals(listOf("qiqi"), state.bots.map { it.id })
        // 已落盘：重建 store 也能读到
        assertEquals("qiqi", store.load().activeId)
        assertEquals("七七", store.load().bots.single().name)
    }

    @Test
    fun `已有同 id 时不重复插入`() {
        val store = store()
        store.upsert(bot("qiqi", name = "改过名"))
        val state = store.ensureDefault(BotDefaults.create(avatarImage = null))
        assertEquals(1, state.bots.size)
        assertEquals("改过名", state.bots.single().name)
    }

    @Test
    fun `已有当前 Bot 时补默认 Bot 不抢选择`() {
        val store = store()
        store.upsert(bot("a"))
        store.activate("a")
        val state = store.ensureDefault(BotDefaults.create(avatarImage = null))
        assertEquals("a", state.activeId)
        assertEquals(listOf("qiqi", "a"), state.bots.map { it.id })
    }
}
