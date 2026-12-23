package com.qiqi.agent.voice

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogClientTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `catalog endpoint joins base and relative path once`() {
        assertEquals("https://voice.example/v1/models", VoiceCatalogClient.endpoint("https://voice.example/v1/", "/models"))
        assertEquals("https://voice.example/v1/audio/speech", VoiceCatalogClient.endpoint("https://voice.example/v1", "/audio/speech"))
    }

    @Test
    fun `catalog endpoint does not duplicate a version segment`() {
        assertEquals("https://api.breeze.blue/v1/models", VoiceCatalogClient.endpoint("https://api.breeze.blue/v1", "/v1/models"))
        assertEquals("https://api.breeze.blue/v1/models", VoiceCatalogClient.endpoint("https://api.breeze.blue/v1/", "/v1/models"))
        assertEquals("https://api.breeze.blue/v1/models", VoiceCatalogClient.endpoint("https://api.breeze.blue", "/v1/models"))
        assertEquals("https://api.breeze.blue/v1/text-to-speech", VoiceCatalogClient.endpoint("https://api.breeze.blue/v1", "/v1/text-to-speech"))
    }

    @Test
    fun `catalog endpoint accepts a full custom URL`() {
        assertEquals(
            "https://catalog.example/tenant/voices?language=zh",
            VoiceCatalogClient.endpoint("https://voice.example/v1", "https://catalog.example/tenant/voices?language=zh"),
        )
    }

    @Test
    fun `voice settings expose the selected independent provider`() {
        val first = VoiceProviderProfile.default("one", "第一家")
        val second = VoiceProviderProfile.default("two", "第二家").copy(model = "tts-custom", voice = "warm")
        val settings = VoiceSettings(voiceProviders = listOf(first, second), activeVoiceProviderId = second.id)

        assertEquals("第二家", settings.activeVoiceProvider.name)
        assertEquals("tts-custom", settings.activeVoiceProvider.model)
        assertEquals("warm", settings.activeVoiceProvider.voice)
    }

    @Test
    fun `breeze profile uses xi api key and speech path`() {
        val profile = VoiceProviderProfile.breeze()

        assertEquals(VoiceApiProtocol.BREEZE, profile.protocol)
        assertEquals("https://api.breeze.blue", profile.baseUrl)
        assertEquals("xi-api-key", profile.apiKeyHeader)
        assertEquals("", profile.apiKeyPrefix)
        assertEquals("/v1/text-to-speech", profile.speechPath)
        assertEquals("/v1/models", profile.modelsPath)
        assertEquals("/v1/voices", profile.voicesPath)
    }

    @Test
    fun `protocol switches fill matching provider defaults`() {
        val openAi = VoiceProviderProfile.default()
        val breeze = openAi.withProtocol(VoiceApiProtocol.BREEZE)
        assertEquals(VoiceApiProtocol.BREEZE, breeze.protocol)
        assertEquals("https://api.breeze.blue", breeze.baseUrl)
        assertEquals("xi-api-key", breeze.apiKeyHeader)
        assertEquals("breeze-tts-2", breeze.model)

        val back = breeze.withProtocol(VoiceApiProtocol.OPENAI)
        assertEquals(VoiceApiProtocol.OPENAI, back.protocol)
        assertEquals("https://api.openai.com/v1", back.baseUrl)
        assertEquals("Authorization", back.apiKeyHeader)
        assertEquals("/audio/speech", back.speechPath)
    }

    @Test
    fun `speech engine defaults to system`() {
        val settings = VoiceSettings()
        assertEquals(SpeechEngine.SYSTEM, settings.asrEngine)
        assertEquals("whisper-1", settings.activeSpeechProvider.model)
        assertEquals("https://api.openai.com/v1", settings.activeSpeechProvider.baseUrl)
    }

    @Test
    fun `breeze model parser reads direct array fields`() {
        val root = json.parseToJsonElement(
            """[{"model_id":"breeze-tts-2","name":"Breeze TTS 2"},{"model_id":"breeze-tts-1","name":"Breeze TTS 1"}]""",
        )
        val models = VoiceCatalogClient.parseBreezeModels(root)

        assertEquals(2, models.size)
        assertEquals("breeze-tts-2", models[0].id)
        assertEquals("Breeze TTS 2", models[0].label)
    }

    @Test
    fun `openai model parser reads data array`() {
        val root = json.parseToJsonElement("""{"data":[{"id":"tts-1","name":"TTS 1"},"gpt-4o-mini-tts"]}""")
        val models = VoiceCatalogClient.parseModels(root)

        assertEquals(2, models.size)
        assertEquals("tts-1", models[0].id)
        assertEquals("gpt-4o-mini-tts", models[1].id)
    }

    @Test
    fun `breeze voice parser reads voice_id locale and tags`() {
        val root = json.parseToJsonElement(
            """{"voices":[{"voice_id":"voc_123","name":"温柔女声","language_code":"zh","tags":["warm","calm"]}]}""",
        )
        val voices = VoiceCatalogClient.parseBreezeVoices(root)

        assertEquals(1, voices.size)
        assertEquals("voc_123", voices[0].id)
        assertEquals("温柔女声", voices[0].label)
        assertEquals("zh", voices[0].locale)
        assertTrue(voices[0].description.contains("warm"))
    }

    @Test
    fun `openai voice parser tolerates unknown shapes`() {
        val root = json.parseToJsonElement("""{"data":[{"voice_id":"nova"},{"unexpected":true}]}""")
        val voices = VoiceCatalogClient.parseVoices(root)

        assertEquals(1, voices.size)
        assertEquals("nova", voices[0].id)
    }

    @Test
    fun `speech settings expose the selected independent provider`() {
        val first = SpeechProviderProfile.default("one", "第一家")
        val second = SpeechProviderProfile.default("two", "第二家").copy(model = "sensevoice", language = "en")
        val settings = VoiceSettings(speechProviders = listOf(first, second), activeSpeechProviderId = second.id)

        assertEquals("第二家", settings.activeSpeechProvider.name)
        assertEquals("sensevoice", settings.activeSpeechProvider.model)
        assertEquals("en", settings.activeSpeechProvider.language)
    }

    @Test
    fun `speech model parser tolerates model field and plain strings`() {
        val root = json.parseToJsonElement("""{"data":[{"model":"sensevoice"},{"id":"whisper-1","name":"Whisper"},"gpt-4o-transcribe"]}""")
        val models = VoiceCatalogClient.parseModels(root)

        assertEquals(3, models.size)
        assertEquals("sensevoice", models[0].id)
        assertEquals("whisper-1", models[1].id)
        assertEquals("Whisper", models[1].label)
        assertEquals("gpt-4o-transcribe", models[2].id)
    }

    @Test
    fun `transcription parser reads text and nested data`() {
        assertEquals("你好", VoiceAsr.parseText("""{"text":"你好"}"""))
        assertEquals("你好", VoiceAsr.parseText("""{"data":{"text":"你好"}}"""))
        assertEquals("你好", VoiceAsr.parseText("你好"))
        assertEquals("", VoiceAsr.parseText("   "))
    }

    @Test
    fun `teleai short profile uses its own pcm endpoint`() {
        val profile = SpeechProviderProfile.teleai()

        assertEquals(SpeechApiProtocol.TELEAI_SHORT, profile.protocol)
        assertEquals("https://api-maas.teleai.com.cn", profile.baseUrl)
        assertEquals("2202011", profile.model)
        assertEquals("/aipaas/voice/v1/asr/short", profile.transcribePath)
        assertEquals("Bearer ", profile.apiKeyPrefix)
    }

    @Test
    fun `speech protocol switch fills matching preset`() {
        val xing = SpeechProviderProfile.default().withProtocol(SpeechApiProtocol.TELEAI_XING_STREAM)
        assertEquals(SpeechApiProtocol.TELEAI_XING_STREAM, xing.protocol)
        assertEquals("https://api-maas.teleai.com.cn", xing.baseUrl)
        assertEquals("8005200076", xing.model)
        assertEquals("/aipaas/voice/v1/xingAsrStreaming/llm-asr", xing.transcribePath)

        val short = SpeechProviderProfile.teleaiXingStreaming().withProtocol(SpeechApiProtocol.TELEAI_SHORT)
        assertEquals(SpeechApiProtocol.TELEAI_SHORT, short.protocol)
        assertEquals("2202011", short.model)
        assertEquals("/aipaas/voice/v1/asr/short", short.transcribePath)

        val preview = SpeechProviderProfile.xingAudioPreview()
        assertEquals(SpeechApiProtocol.OPENAI, preview.protocol)
        assertEquals("https://api.siliconflow.cn/v1", preview.baseUrl)
        assertEquals("XingChenAGI/Xing-Audio4.0-ASR-Preview", preview.model)
    }

    @Test
    fun `teleai short response parser reads sentence texts`() {
        val raw = """{"code":10000,"result":{"sentences":[{"texts":"你好"},{"texts":"世界"}]}}"""
        assertEquals("你好世界", VoiceAsr.parseTeleAiText(raw))
    }

    @Test
    fun `teleai response reports business error code`() {
        val result = VoiceAsr.parseTeleAiResult("{\"code\":10608,\"message\":\"Audio too long\"}")

        assertNull(result.text)
        assertTrue((result.error ?: "").contains("10608"))
    }

    @Test
    fun `breeze header authentication has no bearer prefix`() {
        val profile = VoiceProviderProfile.breeze().copy(apiKey = "brz_test")
        val builder = okhttp3.Request.Builder().url("https://api.breeze.blue/v1/models")
        VoiceCatalogClient.applyHeaders(builder, profile)
        val request = builder.build()

        assertEquals("brz_test", request.header("xi-api-key"))
        assertNull(request.header("Authorization"))
    }
}
