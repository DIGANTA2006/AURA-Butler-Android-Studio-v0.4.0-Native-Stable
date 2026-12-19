package `in`.diganta.aurabutler.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptGuardTest {
    @Test
    fun rejectsUnsupportedKoreanAndTamilHallucinations() {
        // Korean: "의 의" (U+C758 U+C758) - Hangul syllables
        assertEquals(
            "",
            TranscriptGuard.sanitize("의 의", "auto")
        )
        // Tamil: "பார்த்தும் பார்த்தும் பார்த்த" (U+0BAA U+0BBE U+0BB0 U+0BCD U+0BA4 U+0BCD U+0BAA U+0BCD ...)
        assertEquals(
            "",
            TranscriptGuard.sanitize(
                "பார்த்தும் பார்த்தும் பார்த்த",
                "auto"
            )
        )
    }

    @Test
    fun keepsSupportedEnglishBengaliAndHindi() {
        assertEquals(
            "open YouTube and play Pasoori",
            TranscriptGuard.sanitize(
                "open YouTube and play Pasoori",
                "auto"
            )
        )
        // Bengali: "আজকের খবর বলো"
        assertEquals(
            "আজকের খবর বলো",
            TranscriptGuard.sanitize("আজকের খবর বলো", "auto")
        )
        // Hindi: "आज का मौसम बताओ"
        assertEquals(
            "आज का मौसम बताओ",
            TranscriptGuard.sanitize("आज का मौसम बताओ", "auto")
        )
    }

    @Test
    fun collapsesRepeatedTranscript() {
        assertEquals(
            "my battery level",
            TranscriptGuard.sanitize(
                "my battery level is my battery level",
                "en"
            )
        )
        assertEquals(
            "play Pasoori",
            TranscriptGuard.sanitize(
                "play Pasoori play Pasoori",
                "en"
            )
        )
    }
}
