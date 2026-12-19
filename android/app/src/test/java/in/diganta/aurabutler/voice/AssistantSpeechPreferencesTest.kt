package `in`.diganta.aurabutler.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AssistantSpeechPreferencesTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        // Note: AssistantSpeechPreferences requires Android Context for DataStore
        // These tests verify the pure logic constants and data classes
    }

    @Test
    fun constantsAreReasonable() = runTest {
        assertEquals(1.0f, AssistantSpeechPreferences.DEFAULT_RATE, 0.001f)
        assertEquals(1.0f, AssistantSpeechPreferences.DEFAULT_VOLUME, 0.001f)
        assertEquals(0.5f, AssistantSpeechPreferences.MIN_RATE, 0.001f)
        assertEquals(2.0f, AssistantSpeechPreferences.MAX_RATE, 0.001f)
        assertEquals(0.0f, AssistantSpeechPreferences.MIN_VOLUME, 0.001f)
        assertEquals(1.0f, AssistantSpeechPreferences.MAX_VOLUME, 0.001f)
        assertEquals(0.1f, AssistantSpeechPreferences.RATE_STEP, 0.001f)
        assertEquals(0.1f, AssistantSpeechPreferences.VOLUME_STEP, 0.001f)
    }

    @Test
    fun snapshotDataClass() = runTest {
        val snapshot = AssistantSpeechPreferences.Snapshot(
            rateMultiplier = 1.2f,
            volume = 0.8f,
            muted = false
        )
        
        assertEquals(1.2f, snapshot.rateMultiplier, 0.001f)
        assertEquals(0.8f, snapshot.volume, 0.001f)
        assertFalse(snapshot.muted)
    }

    @Test
    fun snapshotDefaults() = runTest {
        val snapshot = AssistantSpeechPreferences.Snapshot()
        
        assertEquals(AssistantSpeechPreferences.DEFAULT_RATE, snapshot.rateMultiplier, 0.001f)
        assertEquals(AssistantSpeechPreferences.DEFAULT_VOLUME, snapshot.volume, 0.001f)
        assertFalse(snapshot.muted)
    }
}
