package com.qiqi.agent.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCatalogClientTest {

    @Test
    fun `catalog endpoint joins base and relative path once`() {
        assertEquals("https://voice.example/v1/models", VoiceCatalogClient.endpoint("https://voice.example/v1/", "/models"))
        assertEquals("https://voice.example/v1/audio/speech", VoiceCatalogClient.endpoint("https://voice.example/v1", "/audio/speech"))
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
}
