package `in`.diganta.aurabutler.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FollowUpWindowPolicyTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        // Note: FollowUpWindowPolicy requires Android Context for DataStore
        // These tests verify the pure logic constants and data classes
    }

    @Test
    fun constantsAreReasonable() = runTest {
        assertEquals(8_000L, FollowUpWindowPolicy.DEFAULT_WINDOW_MS)
        assertEquals(2_000L, FollowUpWindowPolicy.MIN_WINDOW_MS)
        assertEquals(60_000L, FollowUpWindowPolicy.MAX_WINDOW_MS)
    }

    @Test
    fun configDataClass() = runTest {
        val config = FollowUpWindowPolicy.Config(
            enabled = true,
            windowDurationMs = 10_000L,
            requireWakeWord = false,
            maxFollowUpTurns = 5
        )
        
        assertTrue(config.enabled)
        assertEquals(10_000L, config.windowDurationMs)
        assertFalse(config.requireWakeWord)
        assertEquals(5, config.maxFollowUpTurns)
    }

    @Test
    fun configDefaults() = runTest {
        val config = FollowUpWindowPolicy.Config()
        
        assertTrue(config.enabled)
        assertEquals(FollowUpWindowPolicy.DEFAULT_WINDOW_MS, config.windowDurationMs)
        assertFalse(config.requireWakeWord)
        assertEquals(3, config.maxFollowUpTurns)
    }
}
