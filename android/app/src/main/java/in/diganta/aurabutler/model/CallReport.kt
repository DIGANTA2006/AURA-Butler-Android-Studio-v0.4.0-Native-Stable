package `in`.diganta.aurabutler.model

import java.util.UUID

/**
 * A structured post-call brief report persisted locally for every Call Assistant
 * handled call (incoming auto-answered or outbound booking). Fields mirror what
 * the upgraded Calls section displays: caller identity, timing, language,
 * purpose, details, transcript, and attached recording path.
 */
data class CallReport(
    val id: String = UUID.randomUUID().toString(),
    val callerName: String? = null,
    val phoneNumber: String? = null,
    val callType: String = "INCOMING_AUTO_ANSWERED", // INCOMING_AUTO_ANSWERED | OUTBOUND_BOOKING
    val startedAtEpochMs: Long = System.currentTimeMillis(),
    val endedAtEpochMs: Long = 0,
    val connectedAtEpochMs: Long = 0,
    val durationSeconds: Long = 0,
    val detectedLanguage: String? = null,
    val languagesDetected: List<String> = emptyList(),
    val purpose: String? = null,
    val keyDetails: List<String> = emptyList(),
    val actionItems: List<String> = emptyList(),
    val transcript: String? = null,
    val audioPath: String? = null,
    val bookingConfirmed: Boolean = false
) {
    val durationMs: Long
        get() = if (connectedAtEpochMs > 0 && endedAtEpochMs > connectedAtEpochMs) {
            endedAtEpochMs - connectedAtEpochMs
        } else {
            durationSeconds * 1_000L
        }
}
