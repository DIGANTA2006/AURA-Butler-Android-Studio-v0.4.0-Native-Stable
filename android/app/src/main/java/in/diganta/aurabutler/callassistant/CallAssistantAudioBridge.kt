package `in`.diganta.aurabutler.callassistant

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Best-effort speakerphone routing for AURA speech during a cellular call.
 *
 * This does not expose Telecom's downlink/uplink PCM and does not guarantee that
 * an ordinary app can capture microphone input while a carrier call is active.
 * Android's call-audio privacy policy can block or silence the recorder used by
 * CallAssistantEngine. This bridge must therefore be treated as experimental,
 * not as a reliable two-way cellular audio API. It never changes the default dialer.
 *
 * Half-duplex sequencing prevents AURA from trying to run STT during its own
 * TTS playback when microphone input is available.
 */
class CallAssistantAudioBridge(
    private val context: Context,
    private val audioManager: AudioManager
) {
    private companion object {
        const val TAG = "CallAssistantAudioBridge"
    }

    private var speakerphoneWasOn: Boolean = false
    private var savedAudioMode: Int = AudioManager.MODE_NORMAL
    private var volumeWasSet: Boolean = false
    private var savedStreamVolume: Int = -1
    private var bridgeActive: Boolean = false

    fun isBridgeActive(): Boolean = bridgeActive

    /**
     * Enter bridge mode: enable speakerphone, set mode to MODE_IN_COMMUNICATION,
     * and raise call/stream volume so both sides are audible on the speaker.
     * Returns the previous state so it can be restored.
     */
    fun enterBridge(): Boolean {
        if (bridgeActive) return true
        bridgeActive = true

        try {
            speakerphoneWasOn = audioManager.isSpeakerphoneOn
            audioManager.isSpeakerphoneOn = true
        } catch (e: Exception) {
            Log.w(TAG, "Could not enable speakerphone", e)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                savedAudioMode = audioManager.mode
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not set communication mode", e)
        }

        try {
            val streamType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                AudioManager.USE_DEFAULT_STREAM_TYPE
            } else {
                AudioManager.STREAM_MUSIC
            }
            savedStreamVolume = audioManager.getStreamVolume(streamType)
            volumeWasSet = true
            audioManager.setStreamVolume(
                streamType,
                audioManager.getStreamMaxVolume(streamType),
                AudioManager.FLAG_PLAY_SOUND or AudioManager.FLAG_SHOW_UI
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not adjust stream volume", e)
        }

        Log.i(TAG, "Audio bridge entered (speakerphone=$speakerphoneWasOn -> on)")
        return true
    }

    /**
     * Exit bridge mode: restore previous speakerphone state, audio mode, and
     * volume. Called on hangup and on user take-over.
     */
    fun exitBridge() {
        if (!bridgeActive) return
        bridgeActive = false

        try {
            audioManager.isSpeakerphoneOn = speakerphoneWasOn
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore speakerphone", e)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                audioManager.mode = savedAudioMode
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore audio mode", e)
        }

        if (volumeWasSet && savedStreamVolume >= 0) {
            try {
                val streamType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AudioManager.USE_DEFAULT_STREAM_TYPE
                } else {
                    AudioManager.STREAM_MUSIC
                }
                audioManager.setStreamVolume(streamType, savedStreamVolume, 0)
            } catch (e: Exception) {
                Log.w(TAG, "Could not restore stream volume", e)
            }
        }

        Log.i(TAG, "Audio bridge exited (state restored)")
    }

    /** Force earpiece routing (used on user take-over so the user holds the phone to their ear). */
    fun routeToEarpiece() {
        try {
            audioManager.isSpeakerphoneOn = false
        } catch (e: Exception) {
            Log.w(TAG, "Could not route to earpiece", e)
        }
    }

    fun release() {
        exitBridge()
    }
}
