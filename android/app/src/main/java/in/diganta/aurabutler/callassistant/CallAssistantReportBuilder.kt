package `in`.diganta.aurabutler.callassistant

import `in`.diganta.aurabutler.model.CallReport

/**
 * Builds a structured post-call brief report from the conversation transcript,
 * detected languages, and call metadata. Pure Kotlin with no Android
 * dependencies so it is unit-testable.
 */
object CallAssistantReportBuilder {

    fun build(
        phoneNumber: String?,
        contactName: String?,
        callType: String,
        startedAtEpochMs: Long,
        connectedAtEpochMs: Long,
        endedAtEpochMs: Long,
        detectedLanguage: String?,
        languagesDetected: List<String>,
        transcript: String?,
        audioPath: String?,
        bookingConfirmed: Boolean,
        purposeHint: String? = null
    ): CallReport {
        val purpose = extractPurpose(transcript) ?: purposeHint?.takeIf(String::isNotBlank)
        val keyDetails = extractKeyDetails(transcript)
        val actionItems = extractActionItems(transcript, bookingConfirmed)
        val durationSeconds = if (connectedAtEpochMs > 0 && endedAtEpochMs > connectedAtEpochMs) {
            (endedAtEpochMs - connectedAtEpochMs) / 1_000L
        } else {
            0L
        }

        return CallReport(
            callerName = contactName,
            phoneNumber = phoneNumber,
            callType = callType,
            startedAtEpochMs = startedAtEpochMs,
            endedAtEpochMs = endedAtEpochMs,
            connectedAtEpochMs = connectedAtEpochMs,
            durationSeconds = durationSeconds,
            detectedLanguage = detectedLanguage,
            languagesDetected = languagesDetected,
            purpose = purpose,
            keyDetails = keyDetails,
            actionItems = actionItems,
            transcript = transcript,
            audioPath = audioPath,
            bookingConfirmed = bookingConfirmed
        )
    }

    private fun extractPurpose(transcript: String?): String? {
        val text = transcript ?: return null
        val lower = text.lowercase()
        return when {
            lower.contains("appointment") || lower.contains("অ্যাপয়েন্টমেন্ট") || lower.contains("अपॉइंटमेंट") ->
                "Schedule an appointment or meeting"
            lower.contains("book") || lower.contains("বুক") || lower.contains("बुक") ->
                "Make a booking"
            lower.contains("call") || lower.contains("কথা বলা") || lower.contains("बात") ->
                "General inquiry call"
            else -> null
        }
    }

    private fun extractKeyDetails(transcript: String?): List<String> {
        val text = transcript ?: return emptyList()
        return buildList {
            if (text.contains("name") || text.contains("নাম") || text.contains("नाम")) {
                add("Caller name mentioned in transcript")
            }
            if (text.contains("date") || text.contains("তারিখ") || text.contains("तारीख")) {
                add("Date/time referenced in transcript")
            }
            if (text.contains("number") || text.contains("ফোন") || text.contains("फोन")) {
                add("Contact number referenced in transcript")
            }
        }
    }

    private fun extractActionItems(transcript: String?, bookingConfirmed: Boolean): List<String> {
        return buildList {
            if (bookingConfirmed) add("Confirm booking details with caller")
            val text = transcript ?: return@buildList
            if (text.contains("message") || text.contains("বার্তা") || text.contains("संदेश")) {
                add("Relay caller message to owner")
            }
        }
    }
}
