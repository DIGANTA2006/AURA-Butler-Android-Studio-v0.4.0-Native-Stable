package `in`.diganta.aurabutler.callassistant

import android.content.Context
import `in`.diganta.aurabutler.model.CallAssistantSettings

/**
 * Runtime configuration for the Call Assistant. All timeouts are chosen so a live
 * call never hangs: each turn has a bounded listen window and each TTS utterance
 * has a bounded completion wait.
 */
object CallAssistantConfig {
    const val DEFAULT_RING_DELAY_SECONDS = 27
    const val MIN_RING_DELAY_SECONDS = 10
    const val MAX_RING_DELAY_SECONDS = 45

    const val TTS_ACOUSTIC_SETTLE_MS = 300
    const val LISTEN_MAX_SECONDS = 25
    const val LISTEN_EOS_SILENCE_MS = 900
    const val TURN_MAX_SECONDS = 45
    const val TURN_MAX_COUNT = 8
    const val CONNECT_TIMEOUT_MS = 4000

    const val CALL_REPORT_NOTIFICATION_ID = 3201
    const val CALL_ASSISTANT_FOREGROUND_ID = 3202
    const val CALL_CONTROL_NOTIFICATION_ID = 3203

    val defaultSettings: CallAssistantSettings = CallAssistantSettings()

    fun normalizeRingDelay(seconds: Int): Int =
        seconds.coerceIn(MIN_RING_DELAY_SECONDS, MAX_RING_DELAY_SECONDS)
}
