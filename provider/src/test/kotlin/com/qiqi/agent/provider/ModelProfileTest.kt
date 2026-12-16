package com.qiqi.agent.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProfileTest {

    private fun provider(vararg models: ModelProfile) = ProviderProfile(
        name = "测试",
        baseUrl = "https://api.example.com/v1",
        apiKey = "sk-x",
        modelProfiles = models.toList(),
    )

    @Test
    fun `模型名列表从逐模型配置派生`() {
        val p = provider(
            ModelProfile(id = "a", name = "deepseek-v4.1-flash"),
            ModelProfile(id = "b", name = "deepseek-v4.1-pro"),
        )
        assertEquals(listOf("deepseek-v4.1-flash", "deepseek-v4.1-pro"), p.models)
    }

    @Test
    fun `有模型且有 Key 才算可用`() {
        assertTrue(provider(ModelProfile(id = "a", name = "m")).isUsable)
        assertTrue(!provider().isUsable)
        assertTrue(!provider(ModelProfile(id = "a", name = "m")).copy(apiKey = "").isUsable)
        assertTrue(!provider(ModelProfile(id = "a", name = "m")).copy(enabled = false).isUsable)
    }

    @Test
    fun `按名字查模型配置`() {
        val p = provider(
            ModelProfile(id = "a", name = "m1", maxOutputTokens = 8192),
            ModelProfile(id = "b", name = "m2"),
        )
        assertEquals(8192, p.modelProfile("m1")?.maxOutputTokens)
        assertNull(p.modelProfile("nope"))
    }

    @Test
    fun `重新获取模型时保留已有的逐模型配置`() {
        val p = provider(
            ModelProfile(id = "a", name = "m1", maxOutputTokens = 1234, headers = mapOf("X" to "1")),
            ModelProfile(id = "b", name = "gone"),
        )
        val updated = p.withModelNames(listOf("m1", "m3"))

        assertEquals(listOf("m1", "m3"), updated.models)
        // m1 的设置要保住
        assertEquals(1234, updated.modelProfile("m1")?.maxOutputTokens)
        assertEquals(mapOf("X" to "1"), updated.modelProfile("m1")?.headers)
        // 消失的模型被移除，新模型是默认配置
        assertNull(updated.modelProfile("gone"))
        assertEquals(setOf(ModelCapability.TOOLS), updated.modelProfile("m3")?.capabilities)
    }

    @Test
    fun `显示名取最后一段`() {
        assertEquals("deepseek-v4.1-flash", ModelProfile(id = "a", name = "codebuddy-global/deepseek-v4.1-flash").displayName)
        assertEquals("m", ModelProfile(id = "a", name = "m").displayName)
    }

    @Test
    fun `当前生效模型带回完整配置`() {
        val p = provider(
            ModelProfile(id = "a", name = "m1", contextWindow = 1_000_000),
            ModelProfile(id = "b", name = "m2"),
        )
        val state = ProviderCatalogState(
            profiles = listOf(p),
            selection = ActiveSelection(p.id, "m1"),
        )
        assertEquals("m1", state.effectiveModel)
        assertEquals(1_000_000, state.effectiveModelProfile?.contextWindow)
    }

    @Test
    fun `选中的模型不在列表里时退回第一个`() {
        val p = provider(ModelProfile(id = "a", name = "m1"), ModelProfile(id = "b", name = "m2"))
        val state = ProviderCatalogState(
            profiles = listOf(p),
            selection = ActiveSelection(p.id, "已删除的模型"),
        )
        assertEquals("m1", state.effectiveModel)
    }

    @Test
    fun `能力与类型的 id 能往返转换`() {
        assertEquals(ModelKind.CHAT, ModelKind.from("chat"))
        assertEquals(ModelKind.CHAT, ModelKind.from("未知"))
        assertEquals(
            setOf(ModelCapability.TOOLS, ModelCapability.VISION),
            ModelCapability.from(listOf("tools", "vision", "不存在")),
        )
    }

    @Test
    fun `自定义请求体按 JSON 解析，非 JSON 当字符串`() {
        val p = provider(
            ModelProfile(
                id = "a",
                name = "m",
                extraBody = mapOf("top_k" to "20", "enable" to "true", "tag" to "abc"),
            ),
        )
        val params = ModelClientFactory.paramsFor(p, "m")
        val extra = params.extra
        assertNotNull(extra)
        // 数字与布尔按 JSON 放，字符串保持字符串
        assertEquals("20", (extra!!["top_k"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertTrue((extra["enable"] as kotlinx.serialization.json.JsonPrimitive).content == "true")
        // 非 JSON 的字符串值当普通字符串，不强行包成 JSON 字符串
        assertEquals("abc", (extra["tag"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun `没有自定义请求体时不生成 extra`() {
        val p = provider(ModelProfile(id = "a", name = "m"))
        assertNull(ModelClientFactory.paramsFor(p, "m").extra)
    }

    @Test
    fun `最大输出配置进入调用参数`() {
        val p = provider(ModelProfile(id = "a", name = "m", maxOutputTokens = 32768))
        assertEquals(32768, ModelClientFactory.paramsFor(p, "m").maxTokens)
    }

    @Test
    fun `默认请求路径是 chat completions`() {
        assertEquals("/chat/completions", provider().effectiveApiPath)
    }

    @Test
    fun `空路径退回默认，缺前导斜杠补齐`() {
        assertEquals("/chat/completions", provider().copy(apiPath = "  ").effectiveApiPath)
        assertEquals("/v1/messages", provider().copy(apiPath = "v1/messages").effectiveApiPath)
        assertEquals("/custom", provider().copy(apiPath = "/custom").effectiveApiPath)
    }

    @Test
    fun `输入模态决定能不能读图`() {
        val textOnly = ModelProfile(id = "a", name = "m")
        assertTrue(!textOnly.acceptsImage)

        val withImage = ModelProfile(
            id = "b",
            name = "m2",
            inputModalities = setOf(ModelModality.TEXT, ModelModality.IMAGE),
        )
        assertTrue(withImage.acceptsImage)
    }

    @Test
    fun `旧配置只有 vision 能力时也能读图`() {
        val legacy = ModelProfile(
            id = "a",
            name = "m",
            capabilities = setOf(ModelCapability.TOOLS, ModelCapability.VISION),
        )
        assertTrue(legacy.acceptsImage)
    }

    @Test
    fun `模态 id 解析忽略未知项`() {
        assertEquals(
            setOf(ModelModality.TEXT, ModelModality.IMAGE),
            ModelModality.from(listOf("text", "image", "audio")),
        )
        assertTrue(ModelModality.from(listOf("audio")).isEmpty())
    }

    @Test
    fun `模型类型与能力的中文标签与界面一致`() {
        assertEquals("聊天", ModelKind.CHAT.label)
        assertEquals("图像", ModelKind.IMAGE.label)
        assertEquals("嵌入", ModelKind.EMBEDDING.label)
        assertEquals("工具", ModelCapability.TOOLS.label)
        assertEquals("推理", ModelCapability.REASONING.label)
        assertEquals("文本", ModelModality.TEXT.label)
        assertEquals("图片", ModelModality.IMAGE.label)
    }

    @Test
    fun `供应商级请求头与模型级请求头合并时模型优先`() {
        val p = provider(
            ModelProfile(id = "a", name = "m", headers = mapOf("X-Trace" to "model")),
        ).copy(headers = mapOf("X-Trace" to "provider", "X-Org" to "org"))

        val merged = p.headers + p.modelProfile("m")!!.headers
        assertEquals("model", merged["X-Trace"])
        assertEquals("org", merged["X-Org"])
    }
}
