package `in`.diganta.aurabutler.runtime

import `in`.diganta.aurabutler.data.AiResponseFormatter
import `in`.diganta.aurabutler.model.ButlerSettings
import java.util.Locale

/** Final deterministic quality boundary for model-generated text. */
object ResponseQualityGate {
    /**
     * Process raw model output for display.
     * 
     * ADR-014: No fixed character truncation caps. Token-aware streaming and
     * chunked continuation are handled by the caller (HybridAiProvider, voice runtime).
     * This gate only performs deduplication and safety normalization.
     */
    fun forDisplay(raw: String, settings: ButlerSettings): String {
        val formatted = AiResponseFormatter.plainText(raw)
        if (formatted.isBlank()) return ""

        val codeSafe = if (AiResponseFormatter.containsFencedCode(formatted)) {
            formatted
        } else {
            deduplicate(formatted)
        }

        // No hard character limit — streaming continuation handles large responses
        // The maxChars concept is deprecated; callers should use token-aware chunking
        return codeSafe
            .replace(
                Regex("(?i)^(certainly|of course),?\\s+(master diganta|sir)[.!,:-]?\\s*"),
                ""
            )
            .trim()
    }

    /**
     * Legacy overload for backward compatibility.
     * @deprecated Use {@link #forDisplay(String, ButlerSettings)} instead.
     */
    @Deprecated("Use forDisplay(raw, settings) — no fixed truncation caps")
    fun forDisplay(raw: String, style: String): String {
        val formatted = AiResponseFormatter.plainText(raw)
        if (formatted.isBlank()) return ""

        val codeSafe = if (AiResponseFormatter.containsFencedCode(formatted)) {
            formatted
        } else {
            deduplicate(formatted)
        }

        // Legacy behavior preserved for existing callers
        val maxChars = when (style.lowercase(Locale.ROOT)) {
            "concise" -> 50_000
            "detailed" -> 500_000
            else -> 200_000
        }

        return codeSafe
            .replace(
                Regex("(?i)^(certainly|of course),?\\s+(master diganta|sir)[.!,:-]?\\s*"),
                ""
            )
            .trim()
            .take(maxChars)
    }

    internal fun deduplicate(raw: String): String {
        val paragraphs = raw.split(Regex("\\n{2,}"))
        val seen = linkedSetOf<String>()
        return paragraphs.mapNotNull { paragraph ->
            val normalized = paragraph
                .lowercase(Locale.ROOT)
                .replace(Regex("\\s+"), " ")
                .trim()
            if (normalized.isBlank() || !seen.add(normalized)) null
            else paragraph.trim()
        }.joinToString("\n\n")
    }
}
