package `in`.diganta.aurabutler.model

/**
 * Call Assistant user settings. Stored as part of ButlerSettings.callAssistant.
 * All values have safe defaults; nothing here requires the default-dialer role.
 */
data class CallAssistantSettings(
    val enabled: Boolean = false,
    val callMode: String = "NOTIFY_ONLY",
    val ringDelaySeconds: Int = 27,
    val recordingEnabled: Boolean = false,
    val disclosureNotice: Boolean = true,
    val greeting: String = "Hello, I am Master's assistant. How may I help you, sir?",
    val ownerTitle: String = "sir",
    val languagePriority: String = "bn,hi,en",
    val takeOverEnabled: Boolean = true
) {
    companion object {
        const val MIN_RING_DELAY_SECONDS = 10
        const val MAX_RING_DELAY_SECONDS = 45
    }
}
