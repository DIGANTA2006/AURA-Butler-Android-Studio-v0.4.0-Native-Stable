package `in`.diganta.aurabutler.callassistant

import java.util.Locale

/**
 * Detects the caller's spoken language from a Whisper transcript and picks the
 * matching reply language for the assistant's next turn. Bengali and Hindi are
 * detected by script ranges; English is the default. This is pure Kotlin with no
 * Android dependencies so it is unit-testable.
 */
object CallAssistantLanguageDetector {

    const val BENGALI = "bn"
    const val HINDI = "hi"
    const val ENGLISH = "en"

    /**
     * Returns the language tag best matching the transcript text, considering a
     * preferred language when the text carries no script signal.
     */
    fun detect(text: String, preferred: String = ENGLISH): String {
        val normalized = text.trim()
        if (normalized.isEmpty()) return preferred.takeIf { it in supportedLanguages } ?: ENGLISH

        val bengaliCount = normalized.count { it.code in 0x0980..0x09FF }
        val devanagariCount = normalized.count { it.code in 0x0900..0x097F }

        return when {
            bengaliCount > 0 && bengaliCount >= devanagariCount -> BENGALI
            devanagariCount > 0 -> HINDI
            else -> preferred.takeIf { it in supportedLanguages } ?: ENGLISH
        }
    }

    val supportedLanguages: Set<String> = setOf(BENGALI, HINDI, ENGLISH)

    fun localeFor(tag: String): Locale = when (tag.lowercase(Locale.ROOT)) {
        BENGALI -> Locale.forLanguageTag("bn-IN")
        HINDI -> Locale.forLanguageTag("hi-IN")
        else -> Locale.UK
    }
}
