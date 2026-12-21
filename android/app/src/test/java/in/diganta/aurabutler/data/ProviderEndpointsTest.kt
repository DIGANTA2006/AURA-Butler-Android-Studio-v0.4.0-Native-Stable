package `in`.diganta.aurabutler.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderEndpointsTest {
    @Test
    fun catalogUrlsAreDistinctFromInferenceUrls() {
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models", ProviderEndpoints.GEMINI_MODELS)
        assertEquals("https://api.groq.com/openai/v1/models", ProviderEndpoints.GROQ_MODELS)
        assertEquals("https://api.groq.com/openai/v1/chat/completions", ProviderEndpoints.GROQ_CHAT_COMPLETIONS)
    }

    @Test
    fun modelSpecificNvidiaEndpointsAreStable() {
        assertEquals("https://integrate.api.nvidia.com/v1/chat/completions", ProviderEndpoints.NVIDIA_CHAT_COMPLETIONS)
        assertEquals("https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.2-klein-4b", ProviderEndpoints.NVIDIA_FLUX_KLEIN_4B)
        assertEquals("https://ai.api.nvidia.com/v1/cosmos/nvidia/cosmos3-nano", ProviderEndpoints.NVIDIA_COSMOS3_NANO)
    }

    @Test
    fun geminiOperationsUseTheSelectedModel() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
            ProviderEndpoints.geminiGenerateContent("gemini-3.5-flash-lite")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:streamGenerateContent?alt=sse",
            ProviderEndpoints.geminiStreamGenerateContent("gemini-3.5-flash-lite")
        )
    }
}
