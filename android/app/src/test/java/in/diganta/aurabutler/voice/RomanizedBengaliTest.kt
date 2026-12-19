package `in`.diganta.aurabutler.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizedBengaliTest {
    @Test
    fun detectsBanglishSentences() {
        assertTrue(RomanizedBengali.isRomanizedBengali("Bolchi kichu habe nato"))
        assertTrue(RomanizedBengali.isRomanizedBengali("Vai Current ki asbe na??"))
    }

    @Test
    fun convertsBanglishToBengaliScript() {
        assertEquals(
            "\u09AC\u09B2\u099B\u09BF \u0995\u09BF\u099B\u09C1 \u09B9\u09AC\u09C7 \u09A8\u09BE\u09A4\u09CB",
            RomanizedBengali.prepareForSpeech("Bolchi kichu habe nato")
        )
        assertEquals(
            "\u098F\u099F\u09BE \u0995\u09C7 \u09AA\u09BE\u09AC\u09B2\u09BF\u0995 \u0995\u09B0\u09C7 \u09A6\u09BF\u09AF\u09BC\u09C7\u099B\u09BF",
            RomanizedBengali.prepareForSpeech("ata ke public kore diyechi")
        )
        assertEquals(
            "\u0986\u09AE\u09BF \u0995\u09BE\u09B2 \u09AF\u09BE\u09AC\u09CB",
            RomanizedBengali.prepareForSpeech("Ami kal jabo")
        )
    }

    @Test
    fun leavesEnglishTextUnchanged() {
        val text = "Your battery level is 100 percent and healthy."
        assertFalse(RomanizedBengali.isRomanizedBengali(text))
        assertEquals(text, RomanizedBengali.prepareForSpeech(text))
        val mixed = "I am Ami, your assistant."
        assertEquals(mixed, RomanizedBengali.prepareForSpeech(mixed))
    }

    @Test
    fun conversionIsIdempotent() {
        val once = RomanizedBengali.prepareForSpeech("Bolchi kichu habe nato")
        assertEquals(once, RomanizedBengali.prepareForSpeech(once))
    }
    @Test
    fun convertsLongMixedBanglishConversationWithoutPhoneticGarbling() {
        val input = "oi tora jabi na tho tahole sir bole chilo mail kore dite ba bole dite je amra korbo na lab kalke Ami jabo na Amar kache kono poll aseni tai ekhane bollam thik ache sorry bhai ami aktu moja marchilam but dhak bhai tui arokom kotha bolle je keu ragbe"
        assertTrue(RomanizedBengali.isRomanizedBengali(input))
        assertEquals(
            "\u0993\u0987 \u09A4\u09CB\u09B0\u09BE \u09AF\u09BE\u09AC\u09BF \u09A8\u09BE \u09A4\u09CB \u09A4\u09BE\u09B9\u09B2\u09C7 \u09B8\u09CD\u09AF\u09BE\u09B0 \u09AC\u09B2\u09C7 \u099B\u09BF\u09B2 \u09AE\u09C7\u0987\u09B2 \u0995\u09B0\u09C7 \u09A6\u09BF\u09A4\u09C7 \u09AC\u09BE \u09AC\u09B2\u09C7 \u09A6\u09BF\u09A4\u09C7 \u09AF\u09C7 \u0986\u09AE\u09B0\u09BE \u0995\u09B0\u09AC\u09CB \u09A8\u09BE \u09B2\u09CD\u09AF\u09BE\u09AC \u0995\u09BE\u09B2\u0995\u09C7 \u0986\u09AE\u09BF \u09AF\u09BE\u09AC\u09CB \u09A8\u09BE \u0986\u09AE\u09BE\u09B0 \u0995\u09BE\u099B\u09C7 \u0995\u09CB\u09A8\u09CB \u09AA\u09CB\u09B2 \u0986\u09B8\u09C7\u09A8\u09BF \u09A4\u09BE\u0987 \u098F\u0996\u09BE\u09A8\u09C7 \u09AC\u09B2\u09B2\u09BE\u09AE \u09A0\u09BF\u0995 \u0986\u099B\u09C7 \u09B8\u09B0\u09BF \u09AD\u09BE\u0987 \u0986\u09AE\u09BF \u098F\u0995\u099F\u09C1 \u09AE\u099C\u09BE \u09AE\u09BE\u09B0\u099B\u09BF\u09B2\u09BE\u09AE \u09AC\u09BE\u099F \u09A6\u09C7\u0996 \u09AD\u09BE\u0987 \u09A4\u09C1\u0987 \u098F\u09B0\u0995\u09AE \u0995\u09A5\u09BE \u09AC\u09B2\u09B2\u09C7 \u09AF\u09C7 \u0995\u09C7\u0989 \u09B0\u09BE\u0997\u09AC\u09C7",
            RomanizedBengali.prepareForSpeech(input)
        )
    }

}