package `in`.diganta.aurabutler.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Follow-Up Listening Window Policy - configurable 8s default window
 * for contextual follow-up commands after AURA responds.
 */
class FollowUpWindowPolicy(private val context: Context) {
    private val dataStore: DataStore<Preferences> = context.dataStore
    private val cache = java.util.concurrent.atomic.AtomicReference<Config>(Config())
    private val scope = CoroutineScope(Dispatchers.IO)

    data class Config(
        val enabled: Boolean = true,
        val windowDurationMs: Long = DEFAULT_WINDOW_MS,
        val requireWakeWord: Boolean = false,
        val maxFollowUpTurns: Int = 3
    )

    companion object {
        const val DEFAULT_WINDOW_MS = 8_000L
        const val MIN_WINDOW_MS = 2_000L
        const val MAX_WINDOW_MS = 60_000L
        private const val KEY_ENABLED = "followup_enabled"
        private const val KEY_WINDOW_MS = "followup_window_ms"
        private const val KEY_REQUIRE_WAKE = "followup_require_wake"
        private const val KEY_MAX_TURNS = "followup_max_turns"

        private val ENABLED_KEY = booleanPreferencesKey(KEY_ENABLED)
        private val WINDOW_KEY = longPreferencesKey(KEY_WINDOW_MS)
        private val REQUIRE_WAKE_KEY = booleanPreferencesKey(KEY_REQUIRE_WAKE)
        private val MAX_TURNS_KEY = intPreferencesKey(KEY_MAX_TURNS)

        @Volatile
        private var INSTANCE: FollowUpWindowPolicy? = null

        fun getInstance(context: Context): FollowUpWindowPolicy {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FollowUpWindowPolicy(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    /** Get current config (cached) */
    fun getConfig(): Config = cache.get()

    /** Initialize from DataStore */
    suspend fun initialize() {
        val prefs = dataStore.data.first()
        val config = Config(
            enabled = prefs[ENABLED_KEY] ?: true,
            windowDurationMs = (prefs[WINDOW_KEY] ?: DEFAULT_WINDOW_MS)
                .coerceIn(MIN_WINDOW_MS, MAX_WINDOW_MS),
            requireWakeWord = prefs[REQUIRE_WAKE_KEY] ?: false,
            maxFollowUpTurns = (prefs[MAX_TURNS_KEY] ?: 3).coerceIn(1, 10)
        )
        cache.set(config)
    }

    /** Update window duration */
    suspend fun setWindowDurationMs(durationMs: Long) {
        val clamped = durationMs.coerceIn(MIN_WINDOW_MS, MAX_WINDOW_MS)
        val current = cache.get()
        val updated = current.copy(windowDurationMs = clamped)
        cache.set(updated)
        dataStore.edit { it[WINDOW_KEY] = clamped }
    }

    /** Enable/disable follow-up window */
    suspend fun setEnabled(enabled: Boolean) {
        val current = cache.get()
        val updated = current.copy(enabled = enabled)
        cache.set(updated)
        dataStore.edit { it[ENABLED_KEY] = enabled }
    }

    /** Set require wake word for follow-up */
    suspend fun setRequireWakeWord(require: Boolean) {
        val current = cache.get()
        val updated = current.copy(requireWakeWord = require)
        cache.set(updated)
        dataStore.edit { it[REQUIRE_WAKE_KEY] = require }
    }

    /** Set max follow-up turns */
    suspend fun setMaxFollowUpTurns(turns: Int) {
        val clamped = turns.coerceIn(1, 10)
        val current = cache.get()
        val updated = current.copy(maxFollowUpTurns = clamped)
        cache.set(updated)
        dataStore.edit { it[MAX_TURNS_KEY] = clamped }
    }
}

/** Top-level DataStore property delegate for FollowUpWindowPolicy */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_followup_policy")
