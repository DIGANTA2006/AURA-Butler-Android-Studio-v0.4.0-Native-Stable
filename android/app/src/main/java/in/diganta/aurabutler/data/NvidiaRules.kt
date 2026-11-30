package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings

/** NVIDIA Nemotron one-key rules. Pure, so they can be unit tested on the JVM. */
object NvidiaRules {
    const val CHAT_MODEL = "nvidia/nemotron-3-super-120b-a12b"

    private val visionPattern = Regex("(^|[/-])(vl|vision)([-.]|$)", RegexOption.IGNORE_CASE)

    fun hasKey(settings: ButlerSettings): Boolean = settings.nvidiaApiKey.isNotBlank()

    /** Chat uses Nemotron when keyed and enabled in Automatic or explicit NVIDIA mode. */
    fun isChatReady(settings: ButlerSettings): Boolean =
        settings.aiEnabled &&
            settings.operatingMode != `in`.diganta.aurabutler.runtime.OperatingMode.DEVICE_ONLY &&
            hasKey(settings) &&
            settings.aiProvider.trim().lowercase() in setOf("", "automatic", "nvidia")

    /** Only NVIDIA model IDs are sent to NVIDIA, so a Groq or Gemini model setting is never reused here. */
    fun chatModel(configuredModel: String): String =
        configuredModel.trim().takeIf { it.startsWith("nvidia/") } ?: CHAT_MODEL

    /** First model in NVIDIA's live catalogue whose name marks it as a vision model. */
    fun pickVisionModel(modelIds: List<String>): String? =
        modelIds.firstOrNull { visionPattern.containsMatchIn(it) }
}