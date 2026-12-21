package `in`.diganta.aurabutler.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeEndpointValidatorTest {
    @Test fun allowsLoopbackOllama() {
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://127.0.0.1:11434/v1")
        )
    }
    @Test fun allowsPrivateLanInferenceEndpoints() {
        assertEquals(
            "http://192.168.1.5:11434/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://192.168.1.5:11434/v1")
        )
        assertEquals(
            "http://172.20.4.11:8000/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://172.20.4.11:8000/v1")
        )
        assertEquals(
            "http://aura.local:8000/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://aura.local:8000/v1")
        )
        assertEquals(
            "http://[fd12:3456:789a::10]:8000/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://[fd12:3456:789a::10]:8000/v1")
        )
    }

    @Test fun stillRejectsPublicPlainHttpEndpoints() {
        val error = runCatching {
            SafeEndpointValidator.normalizeOpenAiEndpoint("http://8.8.8.8:11434/v1")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
    @Test fun rejectsEmbeddedCredentials() {
        val error = runCatching {
            SafeEndpointValidator.normalizeOpenAiEndpoint("https://user:pass@example.com/v1")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
    @Test fun allowsGroqCloudEndpoint() {
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("https://api.groq.com/openai/v1")
        )
    }

    @Test fun allowsNvidiaCloudEndpoint() {
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint("https://integrate.api.nvidia.com/v1")
        )
    }

    @Test fun allowsOnlyTheThreePinnedAuraModalInferenceHosts() {
        assertEquals(
            "https://diganta2006--aura-dual-model-server-qwentext-web.modal.run/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint(
                "https://diganta2006--aura-dual-model-server-qwentext-web.modal.run/v1"
            )
        )
        assertEquals(
            "https://diganta2006--aura-dual-model-server-gemmavision-web.modal.run/v1/chat/completions",
            SafeEndpointValidator.normalizeOpenAiEndpoint(
                "https://diganta2006--aura-dual-model-server-gemmavision-web.modal.run/v1"
            )
        )
        assertTrue(
            runCatching {
                SafeEndpointValidator.normalizeOpenAiEndpoint(
                    "https://attacker.modal.run/v1"
                )
            }.exceptionOrNull() is IllegalArgumentException
        )
    }

    @Test fun stillRejectsUnlistedCloudHosts() {
        val error = runCatching {
            SafeEndpointValidator.normalizeOpenAiEndpoint("https://untrusted.example.net/v1")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}