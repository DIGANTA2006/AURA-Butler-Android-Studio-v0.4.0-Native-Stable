package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings

/** NVIDIA Nemotron and model-routing rules. Pure, so they can be unit tested on the JVM. */
object NvidiaRules {
    const val CHAT_MODEL = "nvidia/nemotron-3-super-120b-a12b"
    const val COSMOS_REASONER_MODEL = "nvidia/cosmos3-nano-reasoner"

    private val visionPattern = Regex("(^|[/-])(vl|vision)([-.]|$)", RegexOption.IGNORE_CASE)

    fun hasKey(settings: ButlerSettings): Boolean = settings.nvidiaApiKey.isNotBlank()

    /**
     * Task-specific NVIDIA tools use the saved key regardless of the selected chat provider.
     * Device-only mode and the global AI switch still forbid network requests.
     */
    fun isTaskApiReady(settings: ButlerSettings): Boolean =
        settings.aiEnabled &&
            settings.operatingMode != `in`.diganta.aurabutler.runtime.OperatingMode.DEVICE_ONLY &&
            hasKey(settings)

    /** Chat uses Nemotron when keyed and enabled in Automatic or explicit NVIDIA mode. */
    fun isChatReady(settings: ButlerSettings): Boolean =
        isTaskApiReady(settings) &&
            settings.aiProvider.trim().lowercase() in setOf("", "automatic", "nvidia")

    /** Only NVIDIA model IDs are sent to NVIDIA, so a Groq or Gemini model setting is never reused here. */
    fun chatModel(configuredModel: String): String =
        configuredModel.trim().takeIf { it.startsWith("nvidia/") } ?: CHAT_MODEL

    /** Prefer Cosmos3 Reasoner only if NVIDIA's authenticated live model catalogue exposes it. */
    fun visionModelCandidates(modelIds: List<String>): List<String> = buildList {
        modelIds.firstOrNull { it.equals(COSMOS_REASONER_MODEL, ignoreCase = true) }?.let(::add)
        modelIds.filter(visionPattern::containsMatchIn).forEach { candidate ->
            if (none { it.equals(candidate, ignoreCase = true) }) add(candidate)
        }
    }

    fun pickVisionModel(modelIds: List<String>): String? = visionModelCandidates(modelIds).firstOrNull()
}