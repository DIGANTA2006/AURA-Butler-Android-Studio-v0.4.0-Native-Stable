package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings

/** NVIDIA one-key rules. Pure, so they can be unit tested on the JVM. */
object NvidiaRules {
    const val CHAT_MODEL = "nvidia/nemotron-3-super-120b-a12b"

    private val visionPattern = Regex("(^|[/-])(vl|vision)([-.]|$)", RegexOption.IGNORE_CASE)

    fun hasKey(settings: ButlerSettings): Boolean = settings.nvidiaApiKey.isNotBlank()

    /** Chat uses Nemotron when the key is set, cloud AI is on, and the provider choice is automatic. */
    fun isChatReady(settings: ButlerSettings): Boolean =
        settings.aiEnabled && hasKey(settings) &&
            settings.aiProvider.trim().lowercase() in setOf("", "automatic")

    /** Only NVIDIA model IDs are sent to NVIDIA, so a Groq or Gemini model setting is never reused here. */
    fun chatModel(configuredModel: String): String =
        configuredModel.trim().takeIf { it.startsWith("nvidia/") } ?: CHAT_MODEL

    /** First model in NVIDIA's live catalogue whose name marks it as a vision model. */
    fun pickVisionModel(modelIds: List<String>): String? =
        modelIds.firstOrNull { visionPattern.containsMatchIn(it) }
}