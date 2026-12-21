package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.runtime.AdaptiveResourceGovernor
import `in`.diganta.aurabutler.runtime.ExecutionMode
import `in`.diganta.aurabutler.runtime.ExecutionPolicy
import `in`.diganta.aurabutler.runtime.OperatingMode
import `in`.diganta.aurabutler.runtime.SecretRedactor
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Privacy-aware optional AI router.
 *
 * Each concrete provider owns its own budget lease. The router never reserves
 * a second quota unit around Gemini/Groq/private-Qwen calls.
 *
 * ADR-014: In DEVICE_ONLY mode, no network calls are made and no budget is consumed.
 * Token-aware streaming replaces fixed character caps.
 *
 * NVIDIA, Gemini, Groq and private OpenAI-compatible providers are dispatched by policy.
 */
class HybridAiProvider(
    private val local: AiProvider = OpenAiCompatibleProvider(),
    private val gemini: AiProvider = GeminiAiProvider(),
    private val groq: AiProvider = GroqAiProvider(),
    private val nvidia: AiProvider? = null,
    private val nvidiaTranslation: NvidiaTranslationProvider = NvidiaTranslationProvider(),
    private val modelRoutingKeyStore: ModelRoutingKeyStore? = null
) : AiProvider {

    private val nvidiaProvider: AiProvider = nvidia ?: NvidiaAiProvider(modelRoutingKeyStore)
    private val circuitBreakers = mapOf(
        PROVIDER_LOCAL to ProviderCircuitBreaker(),
        PROVIDER_GEMINI to ProviderCircuitBreaker(),
        PROVIDER_GROQ to ProviderCircuitBreaker(),
        PROVIDER_NVIDIA to ProviderCircuitBreaker()
    )

    override suspend fun answer(
        message: String,
        context: ConversationContext
    ): String? = tryNvidiaTranslation(message, context)
        ?: runProviders(message, context) { provider -> provider.answer(message, context) }

    override suspend fun answerStreaming(
        message: String,
        context: ConversationContext,
        onDelta: (String) -> Unit
    ): String? {
        val settings = context.settings
        val operatingMode = settings.operatingMode

        // Acquire voice-interactive priority permit for streaming
        val ticket = AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE)

        try {
            val translation = tryNvidiaTranslation(message, context)
            if (!translation.isNullOrBlank()) {
                onDelta(translation)
                return translation
            }
            return runStreamingProviders(message, context, onDelta, operatingMode)
        } finally {
            AdaptiveResourceGovernor.release(ticket)
        }
    }

    /** Routes only explicit, supported language-pair translations to Riva; other prompts use the selected AI provider. */
    private suspend fun tryNvidiaTranslation(message: String, context: ConversationContext): String? {
        return try {
            nvidiaTranslation.translateIfRequested(
                message = message,
                context = context,
                apiKeyOverride = modelRoutingKeyStore?.rivaTranslateApiKey
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Preserve the normal assistant path if the specialist endpoint is unavailable.
            null
        }
    }

    private suspend fun runProviders(
        message: String,
        context: ConversationContext,
        call: suspend (AiProvider) -> String?
    ): String? {
        val settings = context.settings
        val operatingMode = settings.operatingMode

        // ADR-014: DEVICE_ONLY mode makes zero network calls
        if (operatingMode == OperatingMode.DEVICE_ONLY) {
            return if (settings.localAiEnabled && settings.localAiEndpoint.isNotBlank() && settings.localAiModel.isNotBlank()) {
                call(local)
            } else null
        }

        if (!settings.aiEnabled) return null
        val candidates = providerOrder(settings, operatingMode).filter { configured(it, settings) }
        if (candidates.isEmpty()) return null

        val errors = mutableListOf<String>()
        for (candidate in candidates) {
            val circuit = circuitBreakers.getValue(candidate)
            if (!circuit.tryAcquire()) {
                errors += displayName(candidate) + ": temporarily unavailable; " +
                    "retry window " + circuit.remainingSeconds() + "s"
                continue
            }

            val provider = providerFor(candidate)
            try {
                val result = withTimeout(timeoutFor(candidate)) {
                    call(provider)?.takeIf(String::isNotBlank)
                }
                if (result != null) {
                    circuit.recordSuccess()
                    return result
                }

                circuit.recordFailure(System.currentTimeMillis(), quotaLike = false)
                errors += displayName(candidate) + ": returned no usable answer"
            } catch (timeout: TimeoutCancellationException) {
                circuit.recordFailure(System.currentTimeMillis(), quotaLike = false)
                errors += displayName(candidate) + ": request exceeded its provider deadline"
            } catch (cancelled: CancellationException) {
                circuit.abandonProbe()
                throw cancelled
            } catch (error: Exception) {
                circuit.recordFailure(
                    System.currentTimeMillis(),
                    quotaLike = isQuotaFailure(error)
                )
                errors += displayName(candidate) + ": " + safeFailure(error)
            }
        }

        throw IOException(
            errors.joinToString(" Then ").ifBlank {
                "The configured optional AI provider could not answer."
            }
        )
    }

    /**
     * A streaming provider may fail after displaying partial text. Falling
     * through to a second provider after that point would concatenate unrelated
     * completions in the chat UI. Therefore fallback is permitted only before
     * the current provider emits its first visible delta.
     */
    private suspend fun runStreamingProviders(
        message: String,
        context: ConversationContext,
        onDelta: (String) -> Unit,
        operatingMode: OperatingMode
    ): String? {
        val settings = context.settings

        // ADR-014: DEVICE_ONLY mode makes zero network calls
        if (operatingMode == OperatingMode.DEVICE_ONLY) {
            return if (settings.localAiEnabled && settings.localAiEndpoint.isNotBlank() && settings.localAiModel.isNotBlank()) {
                local.answerStreaming(message, context, onDelta)
            } else null
        }

        if (!settings.aiEnabled) return null
        val candidates = providerOrder(settings, operatingMode).filter { configured(it, settings) }
        if (candidates.isEmpty()) return null

        val errors = mutableListOf<String>()
        for (candidate in candidates) {
            val circuit = circuitBreakers.getValue(candidate)
            if (!circuit.tryAcquire()) {
                errors += displayName(candidate) + ": temporarily unavailable; " +
                    "retry window " + circuit.remainingSeconds() + "s"
                continue
            }

            val provider = providerFor(candidate)
            val attemptActive = AtomicBoolean(true)
            val emittedVisibleText = AtomicBoolean(false)
            val emittedCharacters = AtomicInteger(0)

            try {
                val result = withTimeout(timeoutFor(candidate)) {
                    provider.answerStreaming(message, context) { delta ->
                        if (attemptActive.get() && delta.isNotBlank()) {
                            val total = emittedCharacters.addAndGet(delta.length)
                            // ADR-014: No fixed MAX_STREAM_CHARACTERS cap — token-aware continuation handles large responses
                            emittedVisibleText.set(true)
                            onDelta(delta)
                        }
                    }?.takeIf(String::isNotBlank)
                }
                attemptActive.set(false)

                if (result != null) {
                    circuit.recordSuccess()
                    // Some providers use the default non-streaming interface.
                    if (!emittedVisibleText.get()) onDelta(result)
                    return result
                }

                circuit.recordFailure(System.currentTimeMillis(), quotaLike = false)
                errors += displayName(candidate) + ": returned no usable answer"
                if (emittedVisibleText.get()) {
                    throw IOException(
                        displayName(candidate) +
                            " ended after partial output; fallback withheld to prevent mixed answers."
                    )
                }
            } catch (timeout: TimeoutCancellationException) {
                attemptActive.set(false)
                circuit.recordFailure(System.currentTimeMillis(), quotaLike = false)
                if (emittedVisibleText.get()) {
                    throw IOException(
                        displayName(candidate) +
                            " timed out after partial output; retry the turn to avoid duplicated text.",
                        timeout
                    )
                }
                errors += displayName(candidate) + ": request exceeded its provider deadline"
            } catch (cancelled: CancellationException) {
                attemptActive.set(false)
                circuit.abandonProbe()
                throw cancelled
            } catch (error: Exception) {
                attemptActive.set(false)
                circuit.recordFailure(
                    System.currentTimeMillis(),
                    quotaLike = isQuotaFailure(error)
                )
                if (emittedVisibleText.get()) {
                    throw IOException(
                        displayName(candidate) +
                            " failed after partial output; fallback withheld to prevent mixed answers.",
                        error
                    )
                }
                errors += displayName(candidate) + ": " + safeFailure(error)
            }
        }

        throw IOException(
            errors.joinToString(" Then ").ifBlank {
                "The configured optional AI provider could not answer."
            }
        )
    }

    private fun providerFor(name: String): AiProvider = when (name) {
        PROVIDER_LOCAL -> local
        PROVIDER_GEMINI -> gemini
        PROVIDER_GROQ -> groq
        else -> throw IllegalArgumentException("Unknown AI provider.")
    }

    private fun timeoutFor(provider: String): Long = when (provider) {
        PROVIDER_LOCAL -> LOCAL_PROVIDER_TIMEOUT_MS
        PROVIDER_GEMINI -> PUBLIC_PROVIDER_TIMEOUT_MS
        PROVIDER_GROQ -> PUBLIC_PROVIDER_TIMEOUT_MS
        else -> PUBLIC_PROVIDER_TIMEOUT_MS
    }

    private fun safeFailure(error: Exception): String {
        val detail = error.message.orEmpty()
            .replace('\n', ' ')
            .replace('\r', ' ')
            .take(320)
        return SecretRedactor.redact(
            detail.ifBlank { error.javaClass.simpleName },
            240
        )
    }

    private fun isQuotaFailure(error: Exception): Boolean {
        val detail = error.message.orEmpty().lowercase(Locale.ROOT)
        return listOf(
            "quota",
            "rate limit",
            "too many requests",
            "429",
            "resource_exhausted"
        ).any(detail::contains)
    }

    internal fun providerOrder(settings: ButlerSettings, operatingMode: OperatingMode = settings.operatingMode): List<String> {
        val selected = normalizeProvider(settings.aiProvider)
        val nvidiaReady = NvidiaAiProvider.isChatReady(modelRoutingKeyStore, settings)
        if (operatingMode == OperatingMode.DEVICE_ONLY) return listOf(PROVIDER_LOCAL)
        return when (selected) {
            PROVIDER_LOCAL -> listOf(PROVIDER_LOCAL)
            PROVIDER_GEMINI -> buildList {
                add(PROVIDER_GEMINI); add(PROVIDER_LOCAL)
                if (settings.allowPublicAiFallback) add(PROVIDER_GROQ)
            }
            PROVIDER_GROQ -> buildList {
                add(PROVIDER_GROQ); add(PROVIDER_LOCAL)
                if (settings.allowPublicAiFallback) add(PROVIDER_GEMINI)
            }
            PROVIDER_NVIDIA -> buildList {
                add(PROVIDER_NVIDIA); add(PROVIDER_LOCAL)
                if (settings.allowPublicAiFallback) { add(PROVIDER_GEMINI); add(PROVIDER_GROQ) }
            }
            else -> buildList {
                if (nvidiaReady) add(PROVIDER_NVIDIA)
                add(PROVIDER_LOCAL)
                if (settings.allowPublicAiFallback) { add(PROVIDER_GEMINI); add(PROVIDER_GROQ) }
            }
        }
    }

    internal fun configured(provider: String, settings: ButlerSettings): Boolean =
        when (provider) {
            PROVIDER_NVIDIA -> NvidiaAiProvider.isChatReady(modelRoutingKeyStore, settings)
            PROVIDER_LOCAL -> settings.localAiEnabled && settings.localAiEndpoint.isNotBlank() && settings.localAiModel.isNotBlank()
            PROVIDER_GEMINI -> settings.geminiApiKey.isNotBlank()
            PROVIDER_GROQ -> settings.groqApiKey.isNotBlank()
            else -> false
        }

    private fun providerFor(name: String): AiProvider = when (name) {
        PROVIDER_LOCAL -> local
        PROVIDER_GEMINI -> gemini
        PROVIDER_GROQ -> groq
        PROVIDER_NVIDIA -> nvidiaProvider
        else -> throw IllegalArgumentException("Unknown AI provider.")
    }

    private fun timeoutFor(provider: String): Long = when (provider) {
        PROVIDER_LOCAL -> LOCAL_PROVIDER_TIMEOUT_MS
        PROVIDER_NVIDIA -> NVIDIA_PROVIDER_TIMEOUT_MS
        else -> PUBLIC_PROVIDER_TIMEOUT_MS
    }

    private fun safeFailure(error: Exception): String {
        val detail = error.message.orEmpty().replace('\\n', ' ').replace('\\r', ' ').take(320)
        return SecretRedactor.redact(detail.ifBlank { error.javaClass.simpleName }, 240)
    }

    private fun isQuotaFailure(error: Exception): Boolean {
        val detail = error.message.orEmpty().lowercase(Locale.ROOT)
        return listOf("quota", "rate limit", "too many requests", "429", "resource_exhausted").any(detail::contains)
    }

    companion object {
        const val PROVIDER_AUTOMATIC = "automatic"
        const val PROVIDER_LOCAL = "local"
        const val PROVIDER_GEMINI = "gemini"
        const val PROVIDER_GROQ = "groq"
        const val PROVIDER_NVIDIA = "nvidia"

        fun normalizeProvider(value: String): String = when (value.trim().lowercase(Locale.ROOT)) {
            PROVIDER_LOCAL -> PROVIDER_LOCAL
            PROVIDER_GEMINI -> PROVIDER_GEMINI
            PROVIDER_GROQ -> PROVIDER_GROQ
            PROVIDER_NVIDIA -> PROVIDER_NVIDIA
            else -> PROVIDER_AUTOMATIC
        }

        fun publicProviderAllowed(settings: ButlerSettings, provider: String = PROVIDER_NVIDIA): Boolean {
            if (!settings.aiEnabled || settings.operatingMode == OperatingMode.DEVICE_ONLY) return false
            val selected = normalizeProvider(settings.aiProvider)
            return when (normalizeProvider(provider)) {
                PROVIDER_GEMINI -> settings.geminiApiKey.isNotBlank() &&
                    (selected == PROVIDER_GEMINI || (settings.allowPublicAiFallback && selected in setOf(PROVIDER_AUTOMATIC, PROVIDER_NVIDIA)))
                PROVIDER_GROQ -> settings.groqApiKey.isNotBlank() &&
                    (selected == PROVIDER_GROQ || (settings.allowPublicAiFallback && selected in setOf(PROVIDER_AUTOMATIC, PROVIDER_NVIDIA)))
                PROVIDER_NVIDIA -> settings.nvidiaApiKey.isNotBlank() && selected in setOf(PROVIDER_AUTOMATIC, PROVIDER_NVIDIA)
                else -> false
            }
        }

        fun configuredProviderLabel(settings: ButlerSettings): String {
            if (!settings.aiEnabled) return "local-only"
            val selected = normalizeProvider(settings.aiProvider)
            return when {
                selected == PROVIDER_NVIDIA && settings.nvidiaApiKey.isNotBlank() -> "Nemotron 3 Ultra"
                selected == PROVIDER_GEMINI && settings.geminiApiKey.isNotBlank() -> "Gemini"
                selected == PROVIDER_GROQ && settings.groqApiKey.isNotBlank() -> "Groq"
                selected == PROVIDER_LOCAL && settings.localAiEnabled -> "OpenAI-compatible"
                selected == PROVIDER_AUTOMATIC && NvidiaRules.isTaskApiReady(settings) -> "Nemotron 3 Ultra"
                selected == PROVIDER_AUTOMATIC && settings.localAiEnabled -> "OpenAI-compatible"
                selected == PROVIDER_AUTOMATIC && settings.allowPublicAiFallback && settings.geminiApiKey.isNotBlank() -> "Gemini fallback"
                selected == PROVIDER_AUTOMATIC && settings.allowPublicAiFallback && settings.groqApiKey.isNotBlank() -> "Groq fallback"
                else -> "local-only"
            }
        }

        private const val LOCAL_PROVIDER_TIMEOUT_MS = 125_000L
        private const val PUBLIC_PROVIDER_TIMEOUT_MS = 40_000L
        private const val NVIDIA_PROVIDER_TIMEOUT_MS = 125_000L
    }
}

/**
 * Per-router circuit breaker with one half-open recovery probe after cooldown.
 * It deliberately keeps no response or credential data.
 */
private class ProviderCircuitBreaker {
    private var consecutiveFailures = 0
    private var openUntilMs = 0L
    private var halfOpenProbeInFlight = false

    @Synchronized
    fun tryAcquire(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (openUntilMs == 0L) return true
        if (nowMs < openUntilMs) return false
        if (halfOpenProbeInFlight) return false
        halfOpenProbeInFlight = true
        return true
    }

    @Synchronized
    fun recordSuccess() {
        consecutiveFailures = 0
        openUntilMs = 0L
        halfOpenProbeInFlight = false
    }

    @Synchronized
    fun recordFailure(nowMs: Long, quotaLike: Boolean) {
        consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(8)
        halfOpenProbeInFlight = false

        val delayMs = if (quotaLike) {
            QUOTA_COOLDOWN_MS
        } else if (consecutiveFailures >= FAILURE_THRESHOLD) {
            val exponent = (consecutiveFailures - FAILURE_THRESHOLD).coerceIn(0, 4)
            (BASE_COOLDOWN_MS * (1L shl exponent)).coerceAtMost(MAX_COOLDOWN_MS)
        } else {
            0L
        }
        if (delayMs > 0L) openUntilMs = nowMs + delayMs
    }

    @Synchronized
    fun abandonProbe() {
        if (openUntilMs > 0L) halfOpenProbeInFlight = false
    }

    @Synchronized
    fun remainingSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((openUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1_000L

    private companion object {
        const val FAILURE_THRESHOLD = 2
        const val BASE_COOLDOWN_MS = 30_000L
        const val MAX_COOLDOWN_MS = 10 * 60_000L
        const val QUOTA_COOLDOWN_MS = 10 * 60_000L
    }
}
