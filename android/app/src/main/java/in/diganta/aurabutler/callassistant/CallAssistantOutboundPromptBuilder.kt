package `in`.diganta.aurabutler.callassistant

import `in`.diganta.aurabutler.model.CallAssistantSettings
import java.util.Locale

/**
 * Builds the pre-call user confirmation text and the opening booking request
 * spoken to the callee for an outbound booking/appointment call. Pure Kotlin
 * with no Android dependencies so it is unit-testable.
 */
object CallAssistantOutboundPromptBuilder {

    data class BookingDetails(
        val recipientName: String?,
        val phoneNumber: String,
        val purpose: String,
        val preferredDateTime: String?,
        val language: String
    )

    /**
     * User-facing pre-call confirmation shown before dialing. Displays the target
     * number and booking goal; requires explicit user confirmation.
     */
    fun confirmationText(details: BookingDetails): String {
        return buildString {
            appendLine("AURA will prepare a booking call in the phone dialer.")
            appendLine("To: ${details.recipientName ?: details.phoneNumber}")
            appendLine("Number: ${details.phoneNumber}")
            appendLine("Purpose: ${details.purpose}")
            details.preferredDateTime?.let { appendLine("Preferred time: $it") }
            appendLine("Language: ${languageName(details.language)}")
            appendLine()
            appendLine("Open the phone dialer, review the details, and tap Call yourself.")
        }
    }

    private fun languageName(language: String): String =
        when (language.trim().lowercase(Locale.ROOT).substringBefore('-')) {
            "bn" -> "BENGALI"
            "hi" -> "HINDI"
            "en" -> "ENGLISH"
            "auto" -> "AUTO"
            else -> language.trim().uppercase(Locale.ROOT).ifEmpty { "ENGLISH" }
        }

    /**
     * The polite opening request AURA speaks to the callee once they answer,
     * in the requested language.
     */
    fun openingRequest(details: BookingDetails): String {
        return when (details.language.lowercase().takeIf { it.isNotEmpty() }) {
            "bn" -> bengaliOpening(details)
            "hi" -> hindiOpening(details)
            else -> englishOpening(details)
        }
    }

    private fun bengaliOpening(details: BookingDetails): String {
        val name = details.recipientName.orEmpty()
        return "নমস্কার, আমি মালিকের সহকারী। আমি $name এর সাথে ${details.purpose} বিষয়ে একটি অ্যাপয়েন্টমেন্ট বা বুকিং নিশ্চিত করতে কল করছি। দয়া করে একটি সুবিধাজনক তারিখ এবং সময় বলুন।"
    }

    private fun hindiOpening(details: BookingDetails): String {
        val name = details.recipientName.orEmpty()
        return "नमस्ते, मैं मालिक का सहायक हूं। मैं $name के साथ ${details.purpose} के लिए एक अपॉइंटमेंट या बुकिंग पुष्टि करने के लिए कॉल कर रहा हूँ। कृपया एक सुविधाजनक तारीख और समय बताएं।"
    }

    private fun englishOpening(details: BookingDetails): String {
        return "Hello, I am Master's assistant. I'm calling to confirm an appointment or booking with ${details.recipientName.orEmpty()} regarding ${details.purpose}. Could you please suggest a convenient date and time?"
    }
}
