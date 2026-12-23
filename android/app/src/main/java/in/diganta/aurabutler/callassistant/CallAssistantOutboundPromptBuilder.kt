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
            appendLine("AURA will place a SIM call using your current Phone app; AURA will not become the default dialer.")
            appendLine("To: ${details.recipientName ?: details.phoneNumber}")
            appendLine("Number: ${details.phoneNumber}")
            appendLine("Purpose: ${details.purpose}")
            details.preferredDateTime?.let { appendLine("Preferred time: $it") }
            appendLine("Language: ${languageName(details.language)}")
            appendLine()
            appendLine("AURA will identify itself as an AI assistant and attempt the conversation through the speakerphone/microphone bridge. This may not work on every Android device or carrier.")
            appendLine("Your carrier's normal call rates may apply. The call starts only after you confirm.")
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
        return "নমস্কার, আমি AURA, একজন AI সহকারী। আমি ${if (name.isBlank()) "ফোনের মালিকের" else name + " এর"} সঙ্গে ${details.purpose} বিষয়ে কথা বলার জন্য কল করেছি। আপনার সুবিধাজনক তারিখ ও সময় কী হতে পারে?"
    }

    private fun hindiOpening(details: BookingDetails): String {
        val name = details.recipientName.orEmpty()
        return "नमस्ते, मैं AURA, एक AI सहायक हूँ। मैं ${if (name.isBlank()) "फोन के मालिक" else name} की ओर से ${details.purpose} के बारे में बात करने के लिए कॉल कर रहा हूँ। आपके लिए कौन-सी तारीख और समय सुविधाजनक होगा?"
    }

    private fun englishOpening(details: BookingDetails): String {
        val recipient = details.recipientName?.takeIf(String::isNotBlank)?.let { "about an appointment with $it" } ?: "about an appointment"
        val preferred = details.preferredDateTime?.takeIf(String::isNotBlank)?.let { " Preferred time requested: $it." }.orEmpty()
        return "Hello, I am AURA, an AI assistant calling on behalf of the phone owner. I am calling $recipient regarding ${details.purpose}. Could you please tell me what time is available?$preferred"
    }
}
