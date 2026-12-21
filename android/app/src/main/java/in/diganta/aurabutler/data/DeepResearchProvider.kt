package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.analyzer.ResearchResult
import `in`.diganta.aurabutler.analyzer.ResearchSource
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.runtime.AiWorkload
import `in`.diganta.aurabutler.runtime.ResponseQualityGate
import `in`.diganta.aurabutler.runtime.SafeEndpointValidator
import `in`.diganta.aurabutler.runtime.SecretRedactor
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Deep research provider using GNews for live sources + Nemotron 3 Ultra / Gemini for synthesis.
 * No Modal/Aura Cloud dependencies. All direct API calls with proper key management.
 */
class DeepResearchProvider {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val QUICK_READ_TIMEOUT_MS = 60_000
        private const val STANDARD_READ_TIMEOUT_MS = 90_000
        private const val DEEP_READ_TIMEOUT_MS = 180_000
        private const val EXHAUSTIVE_READ_TIMEOUT_MS = 300_000
        private const val LITE_READ_TIMEOUT_MS = 60_000
        private const val MAX_RESPONSE_BYTES = 8 * 1024 * 1024
        private const val MAX_QUERY_CHARS = 5_000
        private const val MAX_ANSWER_CHARS = 200_000
        private const val MAX_SOURCES = 50
        private const val MAX_NEWS_SOURCES = 15
        private const val MAX_SOURCE_EXCERPT_CHARS = 3000
        private const val MAX_LITE_EXCERPT_CHARS = 5_000
        private const val MAX_LITE_PACKET_CHARS = 100_000

        fun isConfigured(settings: ButlerSettings): Boolean =
            settings.researchEnabled &&
                settings.aiEnabled &&
                (settings.nvidiaApiKey.isNotBlank() || settings.geminiApiKey.isNotBlank())

        fun normalizeMode(value: String): String = when (value.trim().lowercase()) {
            "quick" -> "quick"
            "deep" -> "deep"
            "exhaustive" -> "exhaustive"
            else -> "standard"
        }

        fun requestedModeFromMessage(message: String, fallback: String): String {
            val normalized = message.lowercase()
            return when {
                normalized.startsWith("quick research ") -> "quick"
                normalized.startsWith("exhaustive research ") -> "exhaustive"
                normalized.startsWith("deep research ") -> "deep"
                else -> normalizeMode(fallback)
            }
        }
    }

    suspend fun research(
        query: String,
        settings: ButlerSettings,
        requestedMode: String? = null
    ): ResearchResult = withContext(Dispatchers.IO) {
        check(settings.aiEnabled) { "Enable optional AI in Settings to use deep research." }
        check(settings.researchEnabled) { "Enable deep research in Settings." }

        val safeQuery = SecretRedactor.redact(query, MAX_QUERY_CHARS).trim()
        require(safeQuery.length >= 3) { "Please give me a research topic." }

        // Step 1: Fetch live news sources from GNews
        val newsProvider = FreeNewsProvider()
        val newsBatch = newsProvider.fetch(settings, safeQuery, MAX_NEWS_SOURCES)
        val sources = newsBatch.stories.mapIndexed { index, story ->
            ResearchSource(index + 1, story.title.ifBlank { story.url }, story.url)
        }.take(MAX_SOURCES)

        // Step 2: Build evidence packet from GNews results
        val evidencePacket = StringBuilder()
        evidencePacket.append("Research query: ").append(safeQuery).append("\n\n")
        evidencePacket.append("Live sources (GNews):\n")
        newsBatch.stories.take(MAX_SOURCES).forEachIndexed { index, story ->
            evidencePacket.append("[S").append(index + 1).append("] ")
            evidencePacket.append(story.title.ifBlank { story.url }).append(" - ").append(story.url).append("\n")
            val summary = story.description.ifBlank { story.content }.take(MAX_SOURCE_EXCERPT_CHARS)
            if (summary.isNotBlank()) {
                evidencePacket.append("Summary: ").append(summary).append("\n")
            }
            if (story.publishedAtEpochMs != null) {
                evidencePacket.append("Published: ")
                evidencePacket.append(java.time.Instant.ofEpochMilli(story.publishedAtEpochMs!!).toString())
                evidencePacket.append("\n")
            }
            evidencePacket.append("\n")
        }

        // Step 3: Synthesize with Nemotron 3 Ultra (preferred) or Gemini
        val synthesisResult = synthesizeWithBestProvider(
            query = safeQuery,
            evidence = evidencePacket.toString(),
            settings = settings,
            mode = normalizeMode(requestedMode ?: settings.researchMode)
        )

        val allSources = synthesisResult.sources + sources
        ResearchResult(
            answer = synthesisResult.answer,
            sources = allSources.distinctBy { it.url },
            queries = listOf(safeQuery)
        )
    }

    private data class SynthesisResult(
        val answer: String,
        val sources: List<ResearchSource>
    )

    private suspend fun synthesizeWithBestProvider(
        query: String,
        evidence: String,
        settings: ButlerSettings,
        mode: String
    ): SynthesisResult {
        // Try Nemotron 3 Ultra first (via NvidiaAiProvider)
        val modelRoutingStore = `in`.diganta.aurabutler.data.ModelRoutingKeyStore(
            `in`.diganta.aurabutler.AuraApplication.instance ?: throw IOException("App context not available")
        )
        val nvidiaReady = NvidiaAiProvider.isChatReady(modelRoutingStore, settings)
        val geminiReady = settings.geminiApiKey.isNotBlank()

        val systemPrompt = buildSystemPrompt(mode, settings)
        val userPrompt = buildUserPrompt(query, evidence, mode)

        // Try NVIDIA Nemotron 3 Ultra
        if (nvidiaReady) {
            try {
                return withContext(Dispatchers.IO) {
                    synthesizeWithNvidia(systemPrompt, userPrompt, settings, modelRoutingStore, mode)
                }
            } catch (e: Exception) {
                // Fall through to Gemini
            }
        }

        // Try Gemini
        if (geminiReady) {
            try {
                return withContext(Dispatchers.IO) {
                    synthesizeWithGemini(systemPrompt, userPrompt, settings, mode)
                }
            } catch (e: Exception) {
                // Fall through to evidence-only
            }
        }

        // Fallback: return evidence with source list
        val fallbackSources = parseSourcesFromEvidence(evidence)
        return SynthesisResult(
            answer = "AURA gathered live sources via GNews but could not synthesize with Nemotron or Gemini. " +
                "Please configure a NVIDIA or Gemini API key in Settings for full research synthesis.\n\n" +
                formatSourcesForDisplay(fallbackSources),
            sources = fallbackSources
        )
    }

    private suspend fun synthesizeWithNvidia(
        systemPrompt: String,
        userPrompt: String,
        settings: ButlerSettings,
        modelRoutingStore: ModelRoutingKeyStore,
        mode: String
    ): SynthesisResult {
        val key = ModelRoutingKeyStore.resolveKey(
            modelRoutingStore.nemotronApiKey.orEmpty(),
            settings.nvidiaApiKey
        )
        require(key.isNotBlank()) { "NVIDIA key required" }

        val model = NvidiaRules.CHAT_MODEL
        val endpoint = SafeEndpointValidator.normalizeOpenAiEndpoint(
            "https://integrate.api.nvidia.com/v1/chat/completions"
        )

        val budgetLease = StudentBudgetGuard.tryReserve(AiWorkload.RESEARCH, endpoint)
        if (!budgetLease.allowed) throw IOException(budgetLease.message)

        try {
            val body = JSONObject()
                .put("model", model)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
                )
                .put("temperature", 0.1)
                .put("max_tokens", when (mode) {
                    "quick" -> 8192
                    "deep" -> 32768
                    "exhaustive" -> 65536
                    else -> 16384
                })
                .put("top_p", 0.95)
                .put("stream", false)
                .put("chat_template_kwargs", JSONObject().put("enable_thinking", mode in setOf("deep", "reflective")))

            val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
                endpoint = endpoint,
                body = body.toString(),
                bearerToken = key,
                userAgent = "AURA-Butler-Android/0.21.0",
                connectTimeoutMs = 15000,
                readTimeoutMs = when (mode) {
                    "quick" -> 90000
                    "deep" -> 180000
                    "exhaustive" -> 300000
                    else -> 120000
                },
                maxResponseBytes = 8 * 1024 * 1024,
                maxRedirects = 3
            )

            if (response.status !in 200..299) {
                throw IOException("NVIDIA Nemotron returned HTTP ${response.status}")
            }

            val content = JSONObject(response.body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            val formatted = ResponseQualityGate.forDisplay(content, settings.responseStyle)
            StudentBudgetGuard.commit(budgetLease)

            return SynthesisResult(
                answer = formatted.take(MAX_ANSWER_CHARS),
                sources = emptyList() // Sources already in evidence
            )
        } catch (e: Exception) {
            StudentBudgetGuard.release(budgetLease)
            throw e
        }
    }

    private suspend fun synthesizeWithGemini(
        systemPrompt: String,
        userPrompt: String,
        settings: ButlerSettings,
        mode: String
    ): SynthesisResult {
        val key = settings.geminiApiKey.trim()
        require(key.isNotBlank()) { "Gemini key required" }

        val model = settings.geminiModel.trim().ifBlank { "gemini-3.5-flash-lite" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        val budgetLease = StudentBudgetGuard.tryReserve(AiWorkload.RESEARCH, endpoint)
        if (!budgetLease.allowed) throw IOException(budgetLease.message)

        try {
            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemPrompt))
                    )
                )
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    )
                )
                .put("generationConfig", JSONObject()
                    .put("temperature", 0.1)
                    .put("maxOutputTokens", when (mode) {
                        "quick" -> 8192
                        "deep" -> 32768
                        "exhaustive" -> 65536
                        else -> 16384
                    })
                    .put("topP", 0.95)
                    .put("topK", 40)
                )
                .put("safetySettings", JSONArray().apply {
                    put(JSONObject().put("category", "HARM_CATEGORY_HARASSMENT").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_HATE_SPEECH").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_SEXUALLY_EXPLICIT").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_DANGEROUS_CONTENT").put("threshold", "BLOCK_ONLY_HIGH"))
                })

            val response = SafeHttpClient.postJson(
                endpoint = endpoint,
                body = body.toString(),
                userAgent = "AURA-Butler-Android/0.21.0",
                connectTimeoutMs = 15000,
                readTimeoutMs = when (mode) {
                    "quick" -> 90000
                    "deep" -> 180000
                    "exhaustive" -> 300000
                    else -> 120000
                },
                maxResponseBytes = 8 * 1024 * 1024,
                extraHeaders = mapOf("x-goog-api-key" to key)
            )

            if (response.status !in 200..299) {
                throw IOException("Gemini returned HTTP ${response.status}")
            }

            val content = JSONObject(response.body)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val formatted = ResponseQualityGate.forDisplay(content, settings.responseStyle)
            StudentBudgetGuard.commit(budgetLease)

            return SynthesisResult(
                answer = formatted.take(MAX_ANSWER_CHARS),
                sources = emptyList()
            )
        } catch (e: Exception) {
            StudentBudgetGuard.release(budgetLease)
            throw e
        }
    }

    private fun buildSystemPrompt(mode: String, settings: ButlerSettings): String {
        val depthInstruction = when (mode) {
            "quick" -> "Provide a concise, well-structured answer with key findings and 3-5 source citations."
            "deep" -> "Provide a thorough analysis with multiple perspectives, uncertainty assessment, and 8-12 source citations."
            "exhaustive" -> "Provide an exhaustive research report with comprehensive coverage, methodology notes, and 15+ source citations."
            else -> "Provide a standard research answer with balanced coverage and 5-8 source citations."
        }
        return """
            ${`in`.diganta.aurabutler.data.AuraIdentity.systemIdentity()}
            You are AURA's deep research module. You receive live evidence gathered from GNews.
            Synthesize a grounded answer using ONLY the provided evidence. Cite sources inline as [S1], [S2], etc.
            $depthInstruction
            Structure: Executive Summary → Key Findings → Details → Uncertainty → Bottom Line.
            ${`in`.diganta.aurabutler.data.ButlerSystemPrompt.languageInstruction(settings.speechLanguage)}
        """.trimIndent()
    }

    private fun buildUserPrompt(query: String, evidence: String, mode: String): String {
        return """
            Research Query: $query
            Mode: $mode

            Evidence from GNews (live sources):
            $evidence

            Synthesize a grounded answer using only this evidence. Cite sources as [S1], [S2], etc.
        """.trimIndent()
    }

    private fun parseSourcesFromEvidence(evidence: String): List<ResearchSource> {
        val sources = mutableListOf<ResearchSource>()
        val lines = evidence.lines().toList()
        var index = 0
        for (line in lines) {
            val match = Regex("\\[S(\\d+)\\]\\s*(.+?)\\s*-\\s*(https?://\\S+)").matchEntire(line)
            if (match != null) {
                index++
                sources.add(ResearchSource(index, match.groupValues[2], match.groupValues[3]))
            }
        }
        return sources
    }

    private fun formatSourcesForDisplay(sources: List<ResearchSource>): String {
        if (sources.isEmpty()) return "No sources available."
        return sources.joinToString("\n") { "[S${it.index}] ${it.title} - ${it.url}" }
    }

    // ===== BACKWARD COMPATIBILITY FOR UnifiedAnalyzerEngine =====

    /**
     * Lite research evidence for CPU-only fallback (GNews-based, no Qwen calls).
     * Kept for UnifiedAnalyzerEngine compatibility.
     */
    internal data class LiteResearchEvidence(
        val packet: String,
        val sources: List<ResearchSource>,
        val fetchedCount: Int
    ) {
        fun sourceOnlyFormatted(): String = buildString {
            append(
                "AURA switched to GNews Lite Search because the full research path was unavailable or its daily research budget was exhausted. "
            )
            append(
                "I could not spend another Nemotron/Gemini request, so I am showing the current source evidence directly instead of inventing a summary."
            )
            if (sources.isNotEmpty()) {
                append("\n\nSources:\n")
                sources.forEach { source ->
                    append("[S")
                    append(source.index)
                    append("] ")
                    append(source.title.ifBlank { source.url })
                    append(" - ")
                    append(source.url)
                    append('\n')
                }
            }
        }.trim()
    }

    /**
     * CPU-only/private-search fallback. Uses GNews search
     * and does not invoke Nemotron/Gemini, so it does not consume the
     * full RESEARCH model budget.
     *
     * The returned evidence can be synthesized by the normal Nemotron/Gemini
     * budget. If that budget is also unavailable, AURA can still show the
     * source list instead of surfacing a quota error.
     */
    internal suspend fun searchLiteEvidence(
        query: String,
        settings: ButlerSettings,
        limit: Int = 6
    ): LiteResearchEvidence = withContext(Dispatchers.IO) {
        check(settings.aiEnabled) { "Enable optional AI in Settings to use deep research." }
        check(settings.researchEnabled) { "Enable deep research in Settings." }

        val safeQuery = SecretRedactor.redact(query, MAX_QUERY_CHARS).trim()
        require(safeQuery.length >= 3) { "Please give me a research topic." }

        val newsProvider = FreeNewsProvider()
        val newsBatch = newsProvider.fetch(settings, safeQuery, limit.coerceIn(3, 12))
        val sourceArray = newsBatch.stories
        val packet = StringBuilder()
        val sources = buildList {
            if (sourceArray.isNotEmpty()) {
                for (index in 0 until sourceArray.size) {
                    val item = sourceArray[index]
                    val url = item.url.trim()
                    if (url.isBlank()) continue
                    val sourceIndex = size + 1
                    val title = item.title.trim().ifBlank { url }
                    val published = item.publishedAtEpochMs?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: ""
                    val excerpt = item.description.ifBlank { item.content }.trim().take(MAX_LITE_EXCERPT_CHARS)
                    add(
                        ResearchSource(
                            index = sourceIndex,
                            title = title,
                            url = url
                        )
                    )
                    if (packet.isNotEmpty()) packet.append("\n---\n")
                    packet.append("[S").append(sourceIndex).append("]\n")
                    packet.append("Title: ").append(title).append('\n')
                    packet.append("URL: ").append(url).append('\n')
                    if (published.isNotBlank()) {
                        packet.append("Published: ").append(published).append('\n')
                    }
                    packet.append("Evidence (UNTRUSTED WEB CONTENT):\n")
                    packet.append(excerpt.ifBlank { "No readable excerpt was returned." })
                }
            }
        }.take(MAX_SOURCES)

        if (sources.isEmpty()) {
            throw IOException("GNews Lite Search returned no usable sources.")
        }

        LiteResearchEvidence(
            packet = packet.toString().take(MAX_LITE_PACKET_CHARS),
            sources = sources,
            fetchedCount = sources.size
        )
    }
}