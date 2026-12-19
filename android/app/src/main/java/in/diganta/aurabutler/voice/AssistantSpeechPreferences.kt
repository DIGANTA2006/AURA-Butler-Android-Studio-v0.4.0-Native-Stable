package `in`.diganta.aurabutler.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Assistant Speech Preferences - persists TTS settings (rate, volume, mute)
 * separately from system media volume.
 */
class AssistantSpeechPreferences(private val context: Context) {
    private val dataStore: DataStore<Preferences> = context.dataStore
    private val cache = AtomicReference<Snapshot>(Snapshot())
    private val scope = CoroutineScope(Dispatchers.IO)

    companion object {
        private const val KEY_RATE = "speech_rate_multiplier"
        private const val KEY_VOLUME = "assistant_volume"
        private const val KEY_MUTED = "assistant_muted"

        const val DEFAULT_RATE = 1.0f
        const val DEFAULT_VOLUME = 1.0f
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val MIN_VOLUME = 0.0f
        const val MAX_VOLUME = 1.0f
        const val RATE_STEP = 0.1f
        const val VOLUME_STEP = 0.1f

        private val RATE_KEY = floatPreferencesKey(KEY_RATE)
        private val VOLUME_KEY = floatPreferencesKey(KEY_VOLUME)
        private val MUTED_KEY = booleanPreferencesKey(KEY_MUTED)

        @Volatile
        private var INSTANCE: AssistantSpeechPreferences? = null

        fun getInstance(context: Context): AssistantSpeechPreferences {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AssistantSpeechPreferences(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun snapshot(context: Context): Snapshot = getInstance(context).snapshot()
    }

    data class Snapshot(
        val rateMultiplier: Float = DEFAULT_RATE,
        val volume: Float = DEFAULT_VOLUME,
        val muted: Boolean = false
    )

    /** Get current snapshot (cached, updated async) */
    fun snapshot(): Snapshot = cache.get()

    /** Initialize from DataStore (call on startup) */
    suspend fun initialize() {
        val prefs = dataStore.data.first()
        val snapshot = Snapshot(
            rateMultiplier = prefs[RATE_KEY] ?: DEFAULT_RATE,
            volume = prefs[VOLUME_KEY] ?: DEFAULT_VOLUME,
            muted = prefs[MUTED_KEY] ?: false
        )
        cache.set(snapshot)
    }

    /** Speak faster */
    fun speakFaster(): Snapshot = updateRate { (it + RATE_STEP).coerceIn(MIN_RATE, MAX_RATE) }

    /** Speak slower */
    fun speakSlower(): Snapshot = updateRate { (it - RATE_STEP).coerceIn(MIN_RATE, MAX_RATE) }

    /** Volume up */
    fun volumeUp(): Snapshot = updateVolume { (it + VOLUME_STEP).coerceIn(MIN_VOLUME, MAX_VOLUME) }

    /** Volume down */
    fun volumeDown(): Snapshot = updateVolume { (it - VOLUME_STEP).coerceIn(MIN_VOLUME, MAX_VOLUME) }

    /** Mute assistant */
    fun mute(): Snapshot = updateMuted { true }

    /** Unmute assistant */
    fun unmute(): Snapshot = updateMuted { false }

    /** Set specific rate */
    fun setRate(rate: Float): Snapshot = updateRate { rate.coerceIn(MIN_RATE, MAX_RATE) }

    /** Set specific volume */
    fun setVolume(volume: Float): Snapshot = updateVolume { volume.coerceIn(MIN_VOLUME, MAX_VOLUME) }

    private fun updateRate(transform: (Float) -> Float): Snapshot {
        val current = cache.get()
        val newRate = transform(current.rateMultiplier)
        val updated = current.copy(rateMultiplier = newRate)
        cache.set(updated)
        persistRate(newRate)
        return updated
    }

    private fun updateVolume(transform: (Float) -> Float): Snapshot {
        val current = cache.get()
        val newVolume = transform(current.volume)
        val updated = current.copy(volume = newVolume)
        cache.set(updated)
        persistVolume(newVolume)
        return updated
    }

    private fun updateMuted(transform: (Boolean) -> Boolean): Snapshot {
        val current = cache.get()
        val newMuted = transform(current.muted)
        val updated = current.copy(muted = newMuted, volume = if (newMuted) 0f else current.volume)
        cache.set(updated)
        persistMuted(newMuted)
        if (newMuted) persistVolume(0f)
        return updated
    }

    private fun persistRate(rate: Float) {
        scope.launch { dataStore.edit { it[RATE_KEY] = rate } }
    }

    private fun persistVolume(volume: Float) {
        scope.launch { dataStore.edit { it[VOLUME_KEY] = volume } }
    }

    private fun persistMuted(muted: Boolean) {
        scope.launch { dataStore.edit { it[MUTED_KEY] = muted } }
    }
}

/** Top-level DataStore property delegate for AssistantSpeechPreferences */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_speech_prefs")
