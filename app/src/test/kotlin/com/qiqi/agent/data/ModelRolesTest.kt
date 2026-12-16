package com.qiqi.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRolesTest {

    @Test
    fun `默认没有任何用途`() {
        val roles = ModelRoles()
        assertFalse(roles.hasFast)
        ModelRole.entries.forEach {
            assertNull(roles.providerId(it))
            assertNull(roles.model(it))
        }
    }

    @Test
    fun `设置快速模型只动快速模型`() {
        val roles = ModelRoles().with(ModelRole.FAST, "p1", "flash")
        assertTrue(roles.hasFast)
        assertEquals("p1", roles.providerId(ModelRole.FAST))
        assertEquals("flash", roles.model(ModelRole.FAST))
        assertNull(roles.providerId(ModelRole.VISION))
        assertNull(roles.model(ModelRole.IMAGE))
    }

    @Test
    fun `设置视觉模型不影响快速模型`() {
        val roles = ModelRoles()
            .with(ModelRole.FAST, "p1", "flash")
            .with(ModelRole.VISION, "p2", "vl")
        assertEquals("flash", roles.model(ModelRole.FAST))
        assertEquals("p2", roles.providerId(ModelRole.VISION))
        assertEquals("vl", roles.model(ModelRole.VISION))
    }

    @Test
    fun `传空值清除该用途`() {
        val roles = ModelRoles()
            .with(ModelRole.IMAGE, "p1", "img")
            .with(ModelRole.IMAGE, null, null)
        assertNull(roles.providerId(ModelRole.IMAGE))
        assertNull(roles.model(ModelRole.IMAGE))
    }

    @Test
    fun `只有一半参数时视为未设置`() {
        val roles = ModelRoles()
            .with(ModelRole.VIDEO, "p1", "")
            .with(ModelRole.EMBEDDING, "  ", "embed")
        assertNull(roles.providerId(ModelRole.VIDEO))
        assertNull(roles.model(ModelRole.VIDEO))
        assertNull(roles.providerId(ModelRole.EMBEDDING))
        assertNull(roles.model(ModelRole.EMBEDDING))
    }

    @Test
    fun `五种用途互不覆盖`() {
        var roles = ModelRoles()
        ModelRole.entries.forEach { roles = roles.with(it, "p-${it.name}", "m-${it.name}") }
        ModelRole.entries.forEach {
            assertEquals("p-${it.name}", roles.providerId(it))
            assertEquals("m-${it.name}", roles.model(it))
        }
    }

    @Test
    fun `只有快速模型在未配置时退回主对话`() {
        assertTrue(ModelRole.FAST.fallsBackToChat)
        assertFalse(ModelRole.VISION.fallsBackToChat)
        assertFalse(ModelRole.EMBEDDING.fallsBackToChat)
        assertFalse(ModelRole.IMAGE.fallsBackToChat)
        assertFalse(ModelRole.VIDEO.fallsBackToChat)
    }
}
