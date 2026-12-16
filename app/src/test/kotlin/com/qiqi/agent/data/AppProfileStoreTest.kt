package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppProfileStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = AppProfileStore(temp.newFile("profile.json"))

    @Test
    fun `没有文件时是默认身份`() {
        val profile = AppProfileStore(temp.newFolder("empty").resolve("profile.json")).load()
        assertEquals("七七", profile.name)
        assertNull(profile.avatarImage)
        assertEquals("", profile.signature)
    }

    @Test
    fun `坏 JSON 回退成默认身份`() {
        val file = temp.newFile("bad.json")
        file.writeText("{ 这不是 json")
        assertEquals(AppProfile.DEFAULT_NAME, AppProfileStore(file).load().name)
    }

    @Test
    fun `保存后能原样读回`() {
        val store = store()
        store.save(AppProfile(name = "小七", avatarImage = "/tmp/a.jpg", signature = "在写代码"))
        val loaded = store.load()
        assertEquals("小七", loaded.name)
        assertEquals("/tmp/a.jpg", loaded.avatarImage)
        assertEquals("在写代码", loaded.signature)
    }

    @Test
    fun `空名字退回默认名字`() {
        val profile = AppProfile(name = "  ")
        assertEquals(AppProfile.DEFAULT_NAME, profile.displayName)
    }

    @Test
    fun `没写签名时给提示文案`() {
        assertEquals("点这里写一句签名", AppProfile(signature = " ").displaySignature)
        assertEquals("在写代码", AppProfile(signature = "在写代码").displaySignature)
    }
}
