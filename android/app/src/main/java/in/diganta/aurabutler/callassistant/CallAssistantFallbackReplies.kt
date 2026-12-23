package `in`.diganta.aurabutler.callassistant

import `in`.diganta.aurabutler.model.CallAssistantSettings

/**
 * Graceful-degradation scripted replies used when HybridAiProvider is offline,
 * unconfigured, or timed out. Every reply is 1-2 natural spoken sentences,
 * language-matched to the caller, with no markdown/emojis. The caller's intent
 * (who is calling, purpose, message, booking) is still extracted from the
 * transcript heuristically so the full report is still saved.
 */
object CallAssistantFallbackReplies {

    private data class LangReplies(
        val greeting: String,
        val whoAreYou: String,
        val purpose: String,
        val messageRequest: String,
        val bookingRequest: String,
        val confirmBooking: String,
        val didNotCatch: String,
        val stillSilent: String,
        val closing: String,
        val verbalSummary: (caller: String?, purpose: String?) -> String
    )

    private val replies = mapOf(
        "bn" to LangReplies(
            greeting = "নমস্কার, আমি মালিকের সহকারী। আমি কীভাবে আপনাকে সাহায্য করতে পারি?",
            whoAreYou = "আপনি কে বলছেন, দয়া করে বলুন?",
            purpose = "আপনি কল করতে আমাকে কীভাবে সাহায্য করতে পারেন?",
            messageRequest = "আপনার বার্তা আমি মালিককে দেব। দয়া করে বলুন।",
            bookingRequest = "আপনি কোন সভা বা অ্যাপয়েন্টমেন্টের জন্য কল করছেন কি?",
            confirmBooking = "আপনার অ্যাপয়েন্টমেন্ট নিশ্চিত করেছি। ধন্যবাদ।",
            didNotCatch = "দুঃখিত, আমি স্পষ্টভাবে শুনতে পাইনি। দয়া করে আবার বলবেন?",
            stillSilent = "লাইন নীরব থাকলে আমি এখন কল শেষ করছি। বিদায়।",
            closing = "ধন্যবাদ, এখন কল শেষ করছি। বিদায়।",
            verbalSummary = { caller, purpose ->
                "একটি কল এসেছে${caller?.let { " $caller থেকে" } ?: ""}। উদ্দেশ্য: ${purpose ?: "জানা যায়নি"}."
            }
        ),
        "hi" to LangReplies(
            greeting = "नमस्ते, मैं मालिक का सहायक हूं। मैं आपकी कैसे मदद कर सकता हूं?",
            whoAreYou = "आप कौन बोल रहे हैं, कृपया बताएं?",
            purpose = "आप कॉल करने का उद्देश्य क्या है?",
            messageRequest = "मैं आपका संदेश मालिक तक पहुंचाऊंगा। कृपया बताएं।",
            bookingRequest = "क्या आप किसी मीटिंग या अपॉइंटमेंट के बारे में बता रहे हैं?",
            confirmBooking = "आपकी अपॉइंटमेंट पुष्टि हो गई है। धन्यवाद।",
            didNotCatch = "क्षमा करें, मैं वह नहीं पकड़ पाया। कृपया दोहराएं?",
            stillSilent = "लाइन शांत रहने पर मैं अब कॉल समाप्त कर रहा हूँ।",
            closing = "धन्यवाद, कॉल समाप्त कर रहा हूँ।",
            verbalSummary = { caller, purpose ->
                "एक कॉल आया${caller?.let { " $caller से" } ?: ""}। उद्देश्य: ${purpose ?: "जानकारी नहीं मिली"}."
            }
        ),
        "en" to LangReplies(
            greeting = "Hello, I am Master's assistant. How may I help you, sir?",
            whoAreYou = "May I know who is calling, please?",
            purpose = "How can I help you with this call?",
            messageRequest = "I'll pass your message to the owner. Please go ahead.",
            bookingRequest = "Are you calling about a meeting or an appointment?",
            confirmBooking = "Your appointment is confirmed. Thank you.",
            didNotCatch = "Sorry, I didn't catch that. Could you please repeat?",
            stillSilent = "The line is quiet, so I'll end the call now. Goodbye.",
            closing = "Thank you, ending the call now. Goodbye.",
            verbalSummary = { caller, purpose ->
                "A call came in${caller?.let { " from $caller" } ?: ""}. Purpose: ${purpose ?: "not determined"}."
            }
        )
    )

    data class Replies(
        val language: String,
        val greeting: String,
        val whoAreYou: String,
        val purpose: String,
        val messageRequest: String,
        val bookingRequest: String,
        val confirmBooking: String,
        val didNotCatch: String,
        val stillSilent: String,
        val closing: String,
        val verbalSummary: (caller: String?, purpose: String?) -> String
    )

    fun forLanguage(languageTag: String?, settings: CallAssistantSettings): Replies {
        val lang = resolveLanguage(languageTag)
        val base = replies[lang] ?: replies["en"]!!
        val greeting = if (settings.greeting.isNotBlank()) settings.greeting else base.greeting
        return Replies(
            language = lang,
            greeting = greeting,
            whoAreYou = base.whoAreYou,
            purpose = base.purpose,
            messageRequest = base.messageRequest,
            bookingRequest = base.bookingRequest,
            confirmBooking = base.confirmBooking,
            didNotCatch = base.didNotCatch,
            stillSilent = base.stillSilent,
            closing = base.closing,
            verbalSummary = base.verbalSummary
        )
    }

    private fun resolveLanguage(tag: String?): String {
        val normalized = tag?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"
        return when {
            normalized.startsWith("bn") -> "bn"
            normalized.startsWith("hi") -> "hi"
            else -> "en"
        }
    }
}
