package `in`.diganta.aurabutler.callassistant

import org.junit.Assert.assertTrue
import org.junit.Test

class CallAssistantOutboundPromptBuilderTest {

    @Test fun confirmationTextIncludesNumberAndPurpose() {
        val details = CallAssistantOutboundPromptBuilder.BookingDetails(
            recipientName = "Dr. Rahman",
            phoneNumber = "+14155550000",
            purpose = "doctor appointment",
            preferredDateTime = "tomorrow 10am",
            language = "bn"
        )
        val text = CallAssistantOutboundPromptBuilder.confirmationText(details)
        assertTrue(text.contains("+14155550000"))
        assertTrue(text.contains("doctor appointment"))
        assertTrue(text.contains("tomorrow 10am"))
        assertTrue(text.contains("BENGALI"))
        assertTrue(text.contains("current Phone app"))
        assertTrue(text.contains("not become the default dialer"))
        assertTrue(text.contains("speakerphone/microphone bridge"))
    }

    @Test fun openingRequestIsLanguageSpecific() {
        val details = CallAssistantOutboundPromptBuilder.BookingDetails(
            recipientName = "Clinic",
            phoneNumber = "+14155550000",
            purpose = "table booking",
            preferredDateTime = null,
            language = "bn"
        )
        val bengali = CallAssistantOutboundPromptBuilder.openingRequest(details)
        assertTrue(bengali.contains("নমস্কার"))

        val english = CallAssistantOutboundPromptBuilder.openingRequest(
            details.copy(language = "en")
        )
        assertTrue(english.contains("Hello"))
        assertTrue(english.contains("table booking"))
    }
}
