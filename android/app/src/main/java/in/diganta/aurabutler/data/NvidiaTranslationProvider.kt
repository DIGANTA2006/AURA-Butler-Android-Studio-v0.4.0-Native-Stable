package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.runtime.AiWorkload
import `in`.diganta.aurabutler.runtime.ResponseQualityGate
import `in`.diganta.aurabutler.runtime.SecretRedactor
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit translation router for NVIDIA Riva Translate 4B.
 * It deliberately accepts only explicit source/target language pairs. If a pair is
 * unsupported (for example Bengali), the HybridAiProvider leaves the request to Nemotron.
 */
class NvidiaTranslationProvider {
    suspend fun translateIfRequested(
        message: String,
        context: ConversationContext,
        apiKeyOverride: String? = null
    ): String? {
        val task = NvidiaTranslationRouting.parse(message) ?: return null
        val settings = context.settings
        // A dedicated Riva key is a valid credential even when the main NVIDIA chat key is blank.
        val key = ModelRoutingKeyStore.resolveKey(apiKeyOverride.orEmpty(), settings.nvidiaApiKey)
        if (key.isBlank()) return null
        if (!NvidiaRules.isTaskApiReady(settings.copy(nvidiaApiKey = key))) return null

        val lease = StudentBudgetGuard.tryReserve(AiWorkload.TEXT, ENDPOINT, settings.operatingMode)
        if (!lease.allowed) throw IOException(lease.message)

        try {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", "${task.sourceCode}-${task.targetCode}"))
                .put(JSONObject().put("role", "user").put("content", SecretRedactor.redact(task.text, MAX_INPUT_CHARS)))
            val body = JSONObject()
                .put("model", MODEL)
                .put("messages", messages)
                .put("temperature", 0)
                .put("top_p", 0.9)
                .put("max_tokens", 4096)
                .put("stream", false)

            val response = SafeHttpClient.postJsonFollowingTrustedRedirectsCancellable(
                endpoint = ENDPOINT,
                body = body.toString(),
                bearerToken = key,
                userAgent = USER_AGENT,
                connectTimeoutMs = 12_000,
                readTimeoutMs = 90_000,
                maxResponseBytes = 2 * 1024 * 1024,
                maxRedirects = 3
            )
            if (response.status !in 200..299) {
                val detail = runCatching {
                    val root = JSONObject(response.body)
                    root.optJSONObject("error")?.optString("message")
                        ?.ifBlank { root.optString("detail") }
                        ?: root.optString("detail")
                }.getOrDefault("")
                throw IOException(
                    when (response.status) {
                        401, 403 -> "NVIDIA Riva rejected the saved API key."
                        404 -> "NVIDIA Riva Translate endpoint was not found."
                        408, 504 -> "NVIDIA Riva Translate timed out."
                        429 -> "NVIDIA Riva Translate is rate-limited or temporarily busy."
                        else -> SecretRedactor.redact(detail.ifBlank { "NVIDIA Riva returned HTTP ${response.status}." }, 240)
                    }
                )
            }

            val raw = runCatching {
                JSONObject(response.body)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }.getOrElse { throw IOException("NVIDIA Riva returned an unreadable translation response.") }
            val result = ResponseQualityGate.forDisplay(raw, settings)
            if (result.isBlank()) throw IOException("NVIDIA Riva returned an empty translation.")
            StudentBudgetGuard.commit(lease)
            return result
        } catch (cancelled: CancellationException) {
            StudentBudgetGuard.release(lease)
            throw cancelled
        } catch (error: Exception) {
            StudentBudgetGuard.release(lease)
            throw error
        }
    }

    companion object {
        const val MODEL = "nvidia/riva-translate-4b-instruct-v2"
        const val ENDPOINT = "https://integrate.api.nvidia.com/v1/chat/completions"
        const val MAX_INPUT_CHARS = 18_000
        private const val USER_AGENT = "AURA-Butler-Android/0.21.0"
    }
}

internal data class NvidiaTranslationTask(
    val sourceCode: String,
    val targetCode: String,
    val text: String
)

/** Pure parser and language catalogue, covered by unit tests. */
internal object NvidiaTranslationRouting {
    private val requestPattern = Regex(
        """(?is)^\s*(?:please\s+)?translate\s+from\s+([a-z][a-z0-9 -]{0,31}?)\s+(?:to|into)\s+([a-z][a-z0-9 -]{0,31}?)\s*(?::|\r?\n)\s*(\S[\s\S]{0,17999})$"""
    )

    // Riva-Translate-4B-Instruct-v2 documents 37 languages. Bengali is not among them.
    private val languageCodes = mapOf(
        "english" to "en", "en" to "en",
        "czech" to "cs", "cs" to "cs",
        "danish" to "da", "da" to "da",
        "german" to "de", "de" to "de",
        "greek" to "el", "el" to "el",
        "european spanish" to "es-es", "spanish" to "es-es", "es-es" to "es-es",
        "latin american spanish" to "es-us", "latam spanish" to "es-us", "es-us" to "es-us",
        "finnish" to "fi", "fi" to "fi",
        "french" to "fr", "fr" to "fr",
        "hungarian" to "hu", "hu" to "hu",
        "italian" to "it", "it" to "it",
        "lithuanian" to "lt", "lt" to "lt",
        "latvian" to "lv", "lv" to "lv",
        "dutch" to "nl", "nl" to "nl",
        "norwegian" to "no", "no" to "no",
        "polish" to "pl", "pl" to "pl",
        "european portuguese" to "pt-pt", "portuguese" to "pt-pt", "pt-pt" to "pt-pt",
        "brazilian portuguese" to "pt-br", "brazil portuguese" to "pt-br", "pt-br" to "pt-br",
        "romanian" to "ro", "ro" to "ro",
        "russian" to "ru", "ru" to "ru",
        "slovak" to "sk", "sk" to "sk",
        "swedish" to "sv", "sv" to "sv",
        "simplified chinese" to "zh-cn", "chinese" to "zh-cn", "zh-cn" to "zh-cn",
        "traditional chinese" to "zh-tw", "zh-tw" to "zh-tw",
        "japanese" to "ja", "ja" to "ja",
        "hindi" to "hi", "hi" to "hi",
        "korean" to "ko", "ko" to "ko",
        "estonian" to "et", "et" to "et",
        "slovenian" to "sl", "sl" to "sl",
        "bulgarian" to "bg", "bg" to "bg",
        "ukrainian" to "uk", "uk" to "uk",
        "croatian" to "hr", "hr" to "hr",
        "arabic" to "ar", "ar" to "ar",
        "vietnamese" to "vi", "vi" to "vi",
        "turkish" to "tr", "tr" to "tr",
        "indonesian" to "id", "id" to "id",
        "thai" to "th", "th" to "th"
    )

    fun parse(message: String): NvidiaTranslationTask? {
        if (message.length > NvidiaTranslationProvider.MAX_INPUT_CHARS + 200) return null
        val match = requestPattern.matchEntire(message) ?: return null
        fun code(raw: String): String? = languageCodes[
            raw.trim().lowercase().replace(Regex("\\s+"), " ")
        ]
        val source = code(match.groupValues[1]) ?: return null
        val target = code(match.groupValues[2]) ?: return null
        if (source == target) return null
        val text = match.groupValues[3].trim()
        if (text.isBlank() || text.length > NvidiaTranslationProvider.MAX_INPUT_CHARS) return null
        return NvidiaTranslationTask(source, target, text)
    }
}
