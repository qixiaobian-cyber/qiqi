package com.qiqi.agent.data

import com.qiqi.agent.provider.ModelCapability
import com.qiqi.agent.provider.ModelKind
import com.qiqi.agent.provider.ModelModality
import com.qiqi.agent.provider.ModelProfile
import com.qiqi.agent.ui.ProviderDraft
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

    @Test
    fun `用途选择只展示符合已保存能力的模型`() {
        val chat = ModelProfile(id = "chat", name = "chat")
        val vision = chat.copy(
            id = "vision", name = "vision",
            capabilities = setOf(ModelCapability.TOOLS, ModelCapability.VISION),
            inputModalities = setOf(ModelModality.TEXT, ModelModality.IMAGE),
        )
        val embedding = chat.copy(id = "embedding", name = "embedding", kind = ModelKind.EMBEDDING)
        val image = chat.copy(
            id = "image", name = "image", kind = ModelKind.IMAGE,
            capabilities = emptySet(), outputModalities = setOf(ModelModality.IMAGE),
        )
        val imageNameOnly = chat.copy(id = "qwen-image", name = "qwen-image")
        val video = chat.copy(
            id = "wan2.2-i2v-flash", name = "wan2.2-i2v-flash",
            kind = ModelKind.VIDEO,
            inputModalities = setOf(ModelModality.TEXT, ModelModality.IMAGE),
            outputModalities = setOf(ModelModality.VIDEO),
        )

        assertTrue(ModelRole.FAST.accepts(chat))
        assertFalse(ModelRole.FAST.accepts(embedding))
        assertTrue(ModelRole.VISION.accepts(vision))
        assertFalse(ModelRole.VISION.accepts(chat))
        assertTrue(ModelRole.EMBEDDING.accepts(embedding))
        assertTrue(ModelRole.IMAGE.accepts(image))
        assertFalse(ModelRole.IMAGE.accepts(imageNameOnly))
        assertTrue(ModelRole.VIDEO.accepts(video))
        assertFalse(ModelRole.VIDEO.accepts(chat))
    }

    @Test
    fun `模型编辑保存保留供应商配置并更新默认选择`() {
        val model = ModelProfile(id = "chat", name = "chat")
        val draft = ProviderDraft(
            id = "provider", name = "Provider", baseUrl = "https://example.invalid/v1",
            apiKey = "<stored>", selectedModel = "chat", modelProfiles = listOf(model),
        )
        val edited = draft.withModel(model.copy(name = "renamed"), originalName = "chat")

        assertEquals("renamed", edited.selectedModel)
        assertEquals("<stored>", edited.apiKey)
        assertEquals("https://example.invalid/v1", edited.baseUrl)
        assertEquals("renamed", edited.modelProfiles.single().name)
    }

    @Test
    fun `供应商未保存比较忽略探测和选择器状态`() {
        val draft = ProviderDraft(
            id = "provider", name = "Provider", baseUrl = "https://example.invalid/v1",
            fetching = true, fetchMessage = "已获取", fetchOk = true,
            availableModels = listOf("model"), availableOpen = true,
        )
        assertEquals(
            draft.copy(
                fetching = false, fetchMessage = null, fetchOk = false,
                availableModels = emptyList(), availableModelDetails = emptyList(), availableOpen = false,
            ),
            draft.configuration(),
        )
    }
}
