package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.runtime.AdaptiveResourceGovernor
import `in`.diganta.aurabutler.runtime.OperatingMode
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.BeforeClass
import org.junit.Test

class HybridAiProviderRoutingTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setup() {
            AdaptiveResourceGovernor.enableTestMode()
        }
    }

    private val defaultSettings = ButlerSettings(operatingMode = OperatingMode.AUTOMATIC)

    @Test fun automaticRouteIsPrivateOnlyByDefault() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("local"),
            router.providerOrder(defaultSettings.copy(aiProvider = "automatic", operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun automaticRouteMayUsePublicProvidersOnlyAfterExplicitOptIn() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("local", "gemini", "groq"),
            router.providerOrder(defaultSettings.copy(aiProvider = "automatic", allowPublicAiFallback = true, operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun explicitGeminiFallsBackToPrivateQwenWithoutCrossPublicFallback() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("gemini", "local"),
            router.providerOrder(defaultSettings.copy(aiProvider = "gemini", operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun explicitGroqFallsBackToPrivateQwenWithoutCrossPublicFallback() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("groq", "local"),
            router.providerOrder(defaultSettings.copy(aiProvider = "groq", operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun explicitPublicProviderCanCrossFallbackOnlyWhenOptedIn() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("gemini", "local", "groq"),
            router.providerOrder(defaultSettings.copy(aiProvider = "gemini", allowPublicAiFallback = true, operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun explicitGroqCanCrossFallbackToGeminiWhenOptedIn() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("groq", "local", "gemini"),
            router.providerOrder(defaultSettings.copy(aiProvider = "groq", allowPublicAiFallback = true, operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test fun explicitPrivateRemainsPrivateOnly() {
        val router = HybridAiProvider()
        assertEquals(
            listOf("local"),
            router.providerOrder(defaultSettings.copy(aiProvider = "local", operatingMode = OperatingMode.AUTOMATIC))
        )
    }

    @Test
    fun selectedNvidiaProviderIsDispatchedBeforePrivateFallback() = runBlocking {
        val nvidiaProvider = CountingFallbackProvider()
        val router = HybridAiProvider(nvidia = nvidiaProvider)
        val settings = ButlerSettings(
            aiEnabled = true,
            aiProvider = "nvidia",
            nvidiaApiKey = "test-placeholder",
            operatingMode = OperatingMode.AUTOMATIC
        )
        val answer = router.answer("Explain Android foreground services.", makeContext(settings))
        assertEquals("private fallback answer", answer)
        assertEquals(1, nvidiaProvider.calls)
    }

    @Test
    fun automaticGeminiAndGroqFallbackNeedsExplicitOptIn() {
        val router = HybridAiProvider()
        val configured = defaultSettings.copy(aiEnabled = true, geminiApiKey = "gemini-placeholder", groqApiKey = "groq-placeholder")
        assertEquals(listOf("local"), router.providerOrder(configured))
        assertEquals(listOf("local", "gemini", "groq"), router.providerOrder(configured.copy(allowPublicAiFallback = true)))
    }

    private val streamingSettings = ButlerSettings(
        preferredName = "Diganta",
        formOfAddress = "Diganta",
        homeCity = "Kadra, Chandrakona Road",
        homeLatitude = 22.7369,
        homeLongitude = 87.3365,
        spokenReplies = true,
        backgroundReminders = true,
        wakeWordEnabled = false,
        ownerVoiceLockEnabled = false,
        ownerVoiceThreshold = 0.56f,
        speechLanguage = "auto",
        aiEnabled = true,
        aiProvider = "gemini",
        allowPublicAiFallback = false,
        geminiApiKey = "test-gemini-key",
        geminiModel = "gemini-3.5-flash-lite",
        groqApiKey = "",
        nvidiaApiKey = "",
        aiModel = "openai/gpt-oss-20b",
        localAiEnabled = true,
        localAiEndpoint = "http://127.0.0.1:11434/v1/chat/completions",
        localAiModel = "qwen3:4b",
        localAiApiKey = "",
        privateVisionEnabled = true,
        privateVisionEndpoint = "https://diganta2006--aura-dual-model-server-gemmavision-web.modal.run/v1/chat/completions",
        privateVisionModel = "google/gemma-3-4b-it",
        allowAiPrivateContext = false,
        responseStyle = "professional",
        analyzerEnabled = true,
        notificationCaptureEnabled = true,
        cloudAnalyzerSummaries = false,
        proactiveAnalyzerAlerts = true,
        importantMessageVoiceAlerts = true,
        importantMessageSpeakDetailsWhenLocked = false,
        scheduledAnalyzerDigests = true,
        notificationRetentionDays = 7,
        screenAnalysisEnabled = true,
        researchEnabled = true,
        researchEndpoint = "https://diganta2006--aura-dual-model-server-researchgateway-web.modal.run/v1/research",
        researchMode = "quick",
        temporalMemoryEnabled = true,
        smartCommandCorrection = true,
        aiCommandRepairEnabled = true,
        autoPlayYouTube = true,
        youtubeApiKey = "",
        gnewsApiKey = "",
        butlerBanterEnabled = true,
        butlerBanterLevel = 1,
        intelligenceMode = `in`.diganta.aurabutler.model.IntelligenceMode.BALANCED,
        proactiveSuggestionsEnabled = true,
        proactiveAutoExecute = false,
        semanticMemoryEnabled = true,
        memoryConsolidationEnabled = true,
        reasoningMode = "standard",
        maxReasoningSteps = 8,
        maxPlanSteps = 12,
        proactiveAgentSchedule = "default",
        operatingMode = OperatingMode.AUTOMATIC
    )

    @Test
    fun streamingDoesNotFallbackAfterTheFirstProviderEmitsPartialText() = runBlocking {
        val partialProvider = PartialThenFailProvider()
        val fallbackProvider = CountingFallbackProvider()
        val router = HybridAiProvider(
            local = fallbackProvider,
            gemini = partialProvider,
            groq = CountingFallbackProvider()
        )
        val ctx = makeContext(streamingSettings)
        val visible = mutableListOf<String>()
        var failure: IOException? = null

        try {
            router.answerStreaming("Explain an Android foreground service.", ctx) {
                visible += it
            }
        } catch (error: IOException) {
            failure = error
        }

        assertNotNull("The failed partial stream must be surfaced.", failure)
        assertEquals(listOf("first provider partial"), visible)
        assertEquals("A fallback must not append unrelated text.", 0, fallbackProvider.calls)
    }

    @Test
    fun streamingFallsBackWhenTheFirstProviderFailsBeforeVisibleOutput() = runBlocking {
        val failingProvider = FailsBeforeOutputProvider()
        val fallbackProvider = CountingFallbackProvider()
        val router = HybridAiProvider(
            local = fallbackProvider,
            gemini = failingProvider,
            groq = CountingFallbackProvider()
        )
        val ctx = makeContext(streamingSettings)
        val visible = mutableListOf<String>()

        val result = router.answerStreaming("Explain Android lifecycle.", ctx) {
            visible += it
        }

        assertEquals("private fallback answer", result)
        assertEquals(listOf("private fallback answer"), visible)
        assertEquals(1, fallbackProvider.calls)
    }

    @Test
    fun repeatedProviderFailuresOpenCircuitAndSkipRepeatedAttempts() = runBlocking {
        val failingProvider = AlwaysFailingProvider()
        val fallbackProvider = CountingFallbackProvider()
        val router = HybridAiProvider(
            local = fallbackProvider,
            gemini = failingProvider,
            groq = CountingFallbackProvider()
        )
        val ctx = makeContext(streamingSettings)

        repeat(3) {
            assertEquals("private fallback answer", router.answer("Explain Android.", ctx))
        }

        assertEquals("The circuit should stop repeated failing Gemini calls.", 2, failingProvider.calls)
        assertEquals(3, fallbackProvider.calls)
    }

    private fun makeContext(settings: ButlerSettings) = ConversationContext(
        recentMessages = emptyList(),
        memories = emptyList(),
        settings = settings
    )

    private class PartialThenFailProvider : AiProvider {
        override suspend fun answer(
            message: String,
            context: ConversationContext
        ): String? = throw IOException("network lost")

        override suspend fun answerStreaming(
            message: String,
            context: ConversationContext,
            onDelta: (String) -> Unit
        ): String? {
            onDelta("first provider partial")
            throw IOException("network lost after first delta")
        }
    }

    private class FailsBeforeOutputProvider : AiProvider {
        override suspend fun answer(
            message: String,
            context: ConversationContext
        ): String? = throw IOException("temporarily unavailable")

        override suspend fun answerStreaming(
            message: String,
            context: ConversationContext,
            onDelta: (String) -> Unit
        ): String? = throw IOException("temporarily unavailable")
    }

    private class AlwaysFailingProvider : AiProvider {
        var calls = 0
            private set

        override suspend fun answer(
            message: String,
            context: ConversationContext
        ): String? {
            calls += 1
            throw IOException("connection timeout")
        }
    }

    private class CountingFallbackProvider : AiProvider {
        var calls = 0
            private set

        override suspend fun answer(
            message: String,
            context: ConversationContext
        ): String {
            calls += 1
            return "private fallback answer"
        }

        override suspend fun answerStreaming(
            message: String,
            context: ConversationContext,
            onDelta: (String) -> Unit
        ): String {
            calls += 1
            onDelta("private fallback answer")
            return "private fallback answer"
        }
    }
}
