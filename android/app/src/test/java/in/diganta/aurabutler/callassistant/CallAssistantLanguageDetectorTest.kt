package `in`.diganta.aurabutler.callassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class CallAssistantLanguageDetectorTest {

    @Test fun bengaliScriptDetectedAsBengali() {
        assertEquals("bn", CallAssistantLanguageDetector.detect("আপনি কে বলছেন?"))
    }

    @Test fun devanagariScriptDetectedAsHindi() {
        assertEquals("hi", CallAssistantLanguageDetector.detect("आप कौन बोल रहे हैं?"))
    }

    @Test fun latinScriptDefaultsToEnglish() {
        assertEquals("en", CallAssistantLanguageDetector.detect("Hello, how can I help you?"))
    }

    @Test fun emptyTextFallsBackToPreferred() {
        assertEquals("hi", CallAssistantLanguageDetector.detect("", "hi"))
        assertEquals("en", CallAssistantLanguageDetector.detect("", "fr"))
    }

    @Test fun bengaliWinsOverHindiWhenMixedButBengaliDominant() {
        assertEquals("bn", CallAssistantLanguageDetector.detect("নমস্কার नमस्ते"))
    }

    @Test fun supportedLanguagesContainsAllThree() {
        assertEquals(setOf("bn", "hi", "en"), CallAssistantLanguageDetector.supportedLanguages)
    }
}
