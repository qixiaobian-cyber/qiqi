package com.qiqi.agent.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelMetadataTest {
    @Test
    fun infersKnownModelFamiliesWithoutGuessingUnknownLimits() {
        val image = inferModelMetadata("qwen-image-edit-max").profile()
        val chat = inferModelMetadata("Qwen/Qwen2.5-72B-Instruct").profile()
        val embedding = inferModelMetadata("text-embedding-3-large").profile()
        val video = inferModelMetadata("wan2.2-i2v-flash").profile()
        val unknown = inferModelMetadata("custom-model-42")

        assertEquals(ModelKind.IMAGE, image.kind)
        assertTrue(image.supportsImageGeneration)
        assertEquals(ModelKind.CHAT, chat.kind)
        assertFalse(chat.supportsImageGeneration)
        assertEquals(ModelKind.EMBEDDING, embedding.kind)
        assertEquals(ModelKind.VIDEO, video.kind)
        assertTrue(video.supportsVideoGeneration)
        assertTrue(video.supportsImageToVideo)
        assertFalse(chat.supportsVideoGeneration)
        assertNull(unknown.contextWindow)
        assertNull(unknown.maxOutputTokens)
    }

    @Test
    fun parsesOpenRouterArchitectureAndTokenLimits() {
        val models = parseModelMetadata(
            ProviderProtocol.OPENAI,
            """{"data":[{"id":"vendor/chat","architecture":{"input_modalities":["text","image"],"output_modalities":["text"]},"supported_parameters":["tools","reasoning_effort"],"context_length":131072,"top_provider":{"max_completion_tokens":16377}},{"id":"vendor/painter","architecture":{"modality":"text->text+image"},"context_length":8192}]}""",
        ).associateBy { it.id }

        val chat = models.getValue("vendor/chat").profile()
        val image = models.getValue("vendor/painter").profile()
        assertEquals(setOf(ModelModality.TEXT, ModelModality.IMAGE), chat.inputModalities)
        assertEquals(setOf(ModelCapability.TOOLS, ModelCapability.REASONING), chat.capabilities)
        assertEquals(131072, chat.contextWindow)
        assertEquals(16377, chat.maxOutputTokens)
        assertTrue(image.supportsImageGeneration)
    }

    @Test
    fun parsesGeminiLimitsAndKeepsUnspecifiedExistingSettings() {
        val metadata = parseModelMetadata(
            ProviderProtocol.GEMINI,
            """{"models":[{"name":"models/gemini-2.5-flash","inputTokenLimit":1048576,"outputTokenLimit":65536}]}""",
        ).single()
        val base = ModelProfile(
            id = metadata.id,
            name = metadata.id,
            capabilities = setOf(ModelCapability.TOOLS, ModelCapability.SEARCH),
        )
        val result = metadata.applyTo(base)

        assertEquals(1048576, result.contextWindow)
        assertEquals(65536, result.maxOutputTokens)
        assertEquals(setOf(ModelCapability.TOOLS, ModelCapability.SEARCH), result.capabilities)
        assertEquals(base.inputModalities, result.inputModalities)
        assertEquals(setOf(ModelModality.TEXT, ModelModality.IMAGE), metadata.profile().inputModalities)
    }

    @Test
    fun videoModelsNeedExplicitVideoOutputMetadata() {
        val models = parseModelMetadata(
            ProviderProtocol.OPENAI,
            """{"data":[{"id":"video-model","input_modalities":["text","image"],"output_modalities":["video"]},{"id":"chat-model","output_modalities":["text"]}]}""",
        ).associateBy { it.id }

        assertEquals(ModelKind.VIDEO, models.getValue("video-model").profile().kind)
        assertTrue(models.getValue("video-model").profile().supportsImageToVideo)
        assertFalse(models.getValue("chat-model").profile().supportsVideoGeneration)
    }

    @Test
    fun imageGenerationRequiresAnExplicitImageOutput() {
        val byNameOnly = ModelProfile(id = "qwen-image", name = "qwen-image")
        val inputImageOnly = ModelProfile(
            id = "vision-chat", name = "vision-chat",
            inputModalities = setOf(ModelModality.TEXT, ModelModality.IMAGE),
        )
        val explicitImage = ModelProfile(
            id = "image-model", name = "image-model",
            kind = ModelKind.IMAGE,
            capabilities = emptySet(),
            outputModalities = setOf(ModelModality.IMAGE),
        )

        assertFalse(byNameOnly.supportsImageGeneration)
        assertFalse(inputImageOnly.supportsImageGeneration)
        assertTrue(explicitImage.supportsImageGeneration)
        assertTrue(explicitImage.copy(kind = ModelKind.CHAT).supportsImageGeneration)
        assertFalse(explicitImage.copy(outputModalities = setOf(ModelModality.TEXT)).supportsImageGeneration)
    }
}
