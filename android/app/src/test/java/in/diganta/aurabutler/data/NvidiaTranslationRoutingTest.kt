package `in`.diganta.aurabutler.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NvidiaTranslationRoutingTest {
    @Test
    fun parsesExplicitEnglishToHindiTranslation() {
        val task = NvidiaTranslationRouting.parse("Translate from English to Hindi: Good morning, how are you?")
        assertEquals("en", task?.sourceCode)
        assertEquals("hi", task?.targetCode)
        assertEquals("Good morning, how are you?", task?.text)
    }

    @Test
    fun parsesRegionalLanguageCodes() {
        val task = NvidiaTranslationRouting.parse("Please translate from Latin American Spanish into Brazilian Portuguese:\nBuenos días.")
        assertEquals("es-us", task?.sourceCode)
        assertEquals("pt-br", task?.targetCode)
        assertEquals("Buenos días.", task?.text)
    }

    @Test
    fun unsupportedBengaliPairStaysOnGeneralAssistantRoute() {
        assertNull(NvidiaTranslationRouting.parse("Translate from English to Bengali: Hello"))
    }

    @Test
    fun vagueTranslationRequestIsNotStolenFromNemotron() {
        assertNull(NvidiaTranslationRouting.parse("Translate this into Hindi: Hello"))
        assertNull(NvidiaTranslationRouting.parse("What is the best way to translate a document?"))
    }

    @Test
    fun preventsSameLanguageAndOversizeInputs() {
        assertNull(NvidiaTranslationRouting.parse("Translate from English to English: Hello"))
        val tooLong = "a".repeat(NvidiaTranslationProvider.MAX_INPUT_CHARS + 1)
        assertNull(NvidiaTranslationRouting.parse("Translate from English to Hindi: $tooLong"))
    }
}
