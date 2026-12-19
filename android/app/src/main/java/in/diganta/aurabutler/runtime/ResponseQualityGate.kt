package `in`.diganta.aurabutler.runtime

import `in`.diganta.aurabutler.data.AiResponseFormatter
import `in`.diganta.aurabutler.model.ButlerSettings
import java.util.Locale

/** Final deterministic quality boundary for model-generated text. */
object ResponseQualityGate {
    /** Process raw model output without silently truncating long answers or code. */
    fun forDisplay(raw: String, settings: ButlerSettings): String = normalize(raw)

    /**
     * Legacy overload retained for source compatibility. Response style controls provider
     * prompting and persona formatting; it must never impose a hidden character truncation.
     */
    @Deprecated("Use forDisplay(raw, settings); this overload no longer truncates answers")
    fun forDisplay(raw: String, style: String): String = normalize(raw)

    private fun normalize(raw: String): String {
        val formatted = AiResponseFormatter.plainText(raw)
        if (formatted.isBlank()) return ""
        val codeSafe = if (AiResponseFormatter.containsFencedCode(formatted)) {
            formatted
        } else {
            deduplicate(formatted)
        }
        return codeSafe
            .replace(
                Regex("""(?i)^(certainly|of course),?\s+(master diganta|sir)[.!,:-]?\s*"""),
                ""
            )
            .trim()
    }

    internal fun deduplicate(raw: String): String {
        val paragraphs = raw.split(Regex("\n{2,}"))
        val seen = linkedSetOf<String>()
        return paragraphs.mapNotNull { paragraph ->
            val normalized = paragraph
                .lowercase(Locale.ROOT)
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (normalized.isBlank() || !seen.add(normalized)) null
            else paragraph.trim()
        }.joinToString("\n\n")
    }
}
