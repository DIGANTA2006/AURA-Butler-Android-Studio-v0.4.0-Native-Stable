package `in`.diganta.aurabutler.voice

import `in`.diganta.aurabutler.runtime.AuraRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test

class VoiceConversationStateMachineTest {

    private fun makeMachine(
        followUpWindowMs: Long = 1000L,
        scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
        clock: () -> Long = { 1000L }
    ) = VoiceConversationStateMachine(
        followUpWindowMs = followUpWindowMs,
        scope = scope,
        clock = clock
    )

    /** Helper to reach SPEAKING state via valid transitions */
    private fun reachSpeaking(stateMachine: VoiceConversationStateMachine) {
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
        stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
        stateMachine.transition(AuraRuntimeState.GENERATING_RESPONSE, "generating")
        stateMachine.transition(AuraRuntimeState.SPEAKING, "speaking")
    }

    @Test
    fun initialStateIsIdle() {
        val stateMachine = makeMachine()
        
        assertEquals(AuraRuntimeState.IDLE, stateMachine.currentState())
        assertFalse(stateMachine.isFollowUpActive())
        assertNull(stateMachine.getContext())
    }

    @Test
    fun validTransitionIdleToWakeWordDetected() {
        val stateMachine = makeMachine()
        
        val snapshot = stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake word detected")
        
        assertEquals(AuraRuntimeState.WAKE_WORD_DETECTED, snapshot.state)
        assertEquals("wake word detected", snapshot.reason)
        assertTrue(snapshot.changedAtElapsedMs > 0)
    }

    @Test
    fun validTransitionWakeWordToListening() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake word")
        val snapshot = stateMachine.transition(AuraRuntimeState.LISTENING, "start listening")
        
        assertEquals(AuraRuntimeState.LISTENING, snapshot.state)
    }

    @Test
    fun validTransitionListeningToTranscribing() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        val snapshot = stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        
        assertEquals(AuraRuntimeState.TRANSCRIBING, snapshot.state)
    }

    @Test
    fun validTransitionTranscribingToValidating() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        val snapshot = stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
        
        assertEquals(AuraRuntimeState.VALIDATING_COMMAND, snapshot.state)
    }

    @Test
    fun validTransitionValidatingToProcessing() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
        val snapshot = stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
        
        assertEquals(AuraRuntimeState.PROCESSING_COMMAND, snapshot.state)
    }

    @Test
    fun validTransitionProcessingToGenerating() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
        stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
        val snapshot = stateMachine.transition(AuraRuntimeState.GENERATING_RESPONSE, "generating")
        
        assertEquals(AuraRuntimeState.GENERATING_RESPONSE, snapshot.state)
    }

    @Test
    fun validTransitionGeneratingToSpeaking() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
        stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
        stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
        stateMachine.transition(AuraRuntimeState.GENERATING_RESPONSE, "generating")
        val snapshot = stateMachine.transition(AuraRuntimeState.SPEAKING, "speaking")
        
        assertEquals(AuraRuntimeState.SPEAKING, snapshot.state)
    }

    @Test
    fun speakingActivatesFollowUpWindow() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        
        assertTrue(stateMachine.isFollowUpActive())
    }

    @Test
    fun interruptedCancelsFollowUpWindow() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        
        assertTrue(stateMachine.isFollowUpActive())
        
        stateMachine.transition(AuraRuntimeState.INTERRUPTED, "barge in")
        
        assertFalse(stateMachine.isFollowUpActive())
    }

    @Test
    fun pausedCancelsFollowUpWindow() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        assertTrue(stateMachine.isFollowUpActive())
        
        stateMachine.transition(AuraRuntimeState.PAUSED, "user paused")
        
        assertFalse(stateMachine.isFollowUpActive())
    }

    @Test
    fun resumeFromPaused() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        stateMachine.transition(AuraRuntimeState.PAUSED, "paused")
        
        val snapshot = stateMachine.transition(AuraRuntimeState.RESUMING, "resume")
        
        assertEquals(AuraRuntimeState.RESUMING, snapshot.state)
    }

    @Test
    fun resumingCanGoToSpeaking() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        stateMachine.transition(AuraRuntimeState.PAUSED, "paused")
        stateMachine.transition(AuraRuntimeState.RESUMING, "resuming")
        
        val snapshot = stateMachine.transition(AuraRuntimeState.SPEAKING, "speaking again")
        
        assertEquals(AuraRuntimeState.SPEAKING, snapshot.state)
    }

    @Test
    fun cancelledClearsContext() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        
        stateMachine.recordTurn("hello", "hi there", "greeting", listOf("greeting"))
        assertNotNull(stateMachine.getContext())
        
        stateMachine.transition(AuraRuntimeState.CANCELLED, "cancelled")
        
        assertNull(stateMachine.getContext())
    }

    @Test
    fun sessionTimeoutClearsContext() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        
        stateMachine.recordTurn("hello", "hi there", "greeting", listOf("greeting"))
        assertNotNull(stateMachine.getContext())
        
        stateMachine.transition(AuraRuntimeState.SESSION_TIMEOUT, "timeout")
        
        assertNull(stateMachine.getContext())
    }

    @Test
    fun invalidTransitionThrowsAndRecovers() {
        val stateMachine = makeMachine()
        
        // Try to go from IDLE directly to CANCELLED (not allowed from IDLE)
        val snapshot = stateMachine.safeTransition(AuraRuntimeState.CANCELLED, "invalid")
        
        // Should recover to ERROR state
        assertEquals(AuraRuntimeState.ERROR, snapshot.state)
        assertTrue(snapshot.reason.contains("Recovered from invalid transition"))
    }

    @Test
    fun safeTransitionValidTransitionWorks() {
        val stateMachine = makeMachine()
        
        val snapshot = stateMachine.safeTransition(AuraRuntimeState.WAKE_WORD_DETECTED, "valid wake")
        
        assertEquals(AuraRuntimeState.WAKE_WORD_DETECTED, snapshot.state)
    }

    @Test
    fun forceIdleResetsToIdle() {
        val stateMachine = makeMachine()
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        
        val snapshot = stateMachine.forceIdle("test force idle")
        
        assertEquals(AuraRuntimeState.IDLE, snapshot.state)
        assertEquals("test force idle", snapshot.reason)
        assertFalse(stateMachine.isFollowUpActive())
    }

    @Test
    fun recordTurnIncrementsCount() {
        var fakeTime = 1000L
        val stateMachine = makeMachine(clock = { fakeTime })
        
        stateMachine.recordTurn("hello", "hi", "greeting", listOf("hello"))
        fakeTime += 100
        stateMachine.recordTurn("how are you", "good", "status", listOf("status"))
        
        val context = stateMachine.getContext()
        assertNotNull(context)
        assertEquals(2, context?.turnCount)
        assertEquals("how are you", context?.lastUserTranscript)
        assertEquals("good", context?.lastAssistantResponse)
        assertEquals("status", context?.lastIntent)
    }

    @Test
    fun recordTurnRetainsEntities() {
        var fakeTime = 1000L
        val stateMachine = makeMachine(clock = { fakeTime })
        
        stateMachine.recordTurn("weather in London", "sunny", "weather", listOf("London", "weather"))
        fakeTime += 100
        stateMachine.recordTurn("weather in Paris", "rainy", "weather", listOf("Paris", "weather"))
        
        val context = stateMachine.getContext()
        assertNotNull(context)
        assertTrue(context?.topicEntities?.contains("London") == true)
        assertTrue(context?.topicEntities?.contains("Paris") == true)
        assertTrue(context?.topicEntities?.contains("weather") == true)
    }

    @Test
    fun clearContextRemovesRetainedData() {
        val stateMachine = makeMachine()
        
        stateMachine.recordTurn("hello", "hi", "greeting", listOf("hello"))
        assertNotNull(stateMachine.getContext())
        
        stateMachine.clearContext()
        
        assertNull(stateMachine.getContext())
    }

    /** Reach a specific state via valid transitions for testing */
    private fun reachState(stateMachine: VoiceConversationStateMachine, state: AuraRuntimeState) {
        when (state) {
            AuraRuntimeState.WAKE_WORD_DETECTED -> stateMachine.transition(state, "test")
            AuraRuntimeState.AUTHENTICATING_SPEAKER -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.LISTENING -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.TRANSCRIBING -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.WAITING_FOR_UTTERANCE_COMPLETION -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.VALIDATING_COMMAND -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.REQUESTING_CLARIFICATION -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
                stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.PROCESSING_COMMAND -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
                stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.GENERATING_RESPONSE -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
                stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
                stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.THINKING -> {
                stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
                stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
                stateMachine.transition(AuraRuntimeState.TRANSCRIBING, "transcribing")
                stateMachine.transition(AuraRuntimeState.VALIDATING_COMMAND, "validating")
                stateMachine.transition(AuraRuntimeState.PROCESSING_COMMAND, "processing")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.SPEAKING -> reachSpeaking(stateMachine)
            AuraRuntimeState.INTERRUPTED -> {
                reachSpeaking(stateMachine)
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.PAUSED -> {
                reachSpeaking(stateMachine)
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.RESUMING -> {
                reachSpeaking(stateMachine)
                stateMachine.transition(AuraRuntimeState.PAUSED, "paused")
                stateMachine.transition(state, "test")
            }
            AuraRuntimeState.IDLE -> stateMachine.forceIdle("test")
            AuraRuntimeState.ERROR -> stateMachine.safeTransition(AuraRuntimeState.CANCELLED, "test")
            AuraRuntimeState.STOPPED -> stateMachine.shutdown()
            AuraRuntimeState.STOPPING -> stateMachine.transition(state, "test")
            AuraRuntimeState.CANCELLED -> stateMachine.transition(state, "test")
            AuraRuntimeState.SESSION_TIMEOUT -> stateMachine.transition(state, "test")
        }
    }

    @Test
    fun voiceActiveStates() {
        val stateMachine = makeMachine()
        
        val voiceActiveStates = listOf(
            AuraRuntimeState.WAKE_WORD_DETECTED,
            AuraRuntimeState.AUTHENTICATING_SPEAKER,
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.TRANSCRIBING,
            AuraRuntimeState.WAITING_FOR_UTTERANCE_COMPLETION,
            AuraRuntimeState.VALIDATING_COMMAND,
            AuraRuntimeState.REQUESTING_CLARIFICATION,
            AuraRuntimeState.PROCESSING_COMMAND,
            AuraRuntimeState.GENERATING_RESPONSE,
            AuraRuntimeState.THINKING,
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.INTERRUPTED,
            AuraRuntimeState.PAUSED,
            AuraRuntimeState.RESUMING
        )
        
        voiceActiveStates.forEach { state ->
            reachState(stateMachine, state)
            
            assertTrue("State $state should be voice active", stateMachine.isVoiceActive())
            // Reset for next test
            stateMachine.forceIdle("reset")
        }
        
        // IDLE should not be voice active
        assertFalse(stateMachine.isVoiceActive())
    }

    @Test
    fun interruptibleStates() {
        val stateMachine = makeMachine()
        
        val interruptibleStates = listOf(
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.PAUSED,
            AuraRuntimeState.IDLE
        )
        
        interruptibleStates.forEach { state ->
            when (state) {
                AuraRuntimeState.SPEAKING -> reachSpeaking(stateMachine)
                AuraRuntimeState.PAUSED -> {
                    reachSpeaking(stateMachine)
                    stateMachine.transition(AuraRuntimeState.PAUSED, "paused")
                }
                AuraRuntimeState.IDLE -> stateMachine.forceIdle("reset")
                else -> {} // List only contains the 3 values above
            }
            
            assertTrue("State $state should be interruptible", stateMachine.canAcceptInterruption())
            stateMachine.forceIdle("reset")
        }
        
        // LISTENING should not be interruptible
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake")
        stateMachine.transition(AuraRuntimeState.LISTENING, "listening")
        assertFalse(stateMachine.canAcceptInterruption())
    }

    @Test
    fun sessionDurationIncreases() {
        var fakeTime = 1000L
        val stateMachine = makeMachine(clock = { fakeTime })
        
        val duration1 = stateMachine.sessionDurationMs()
        fakeTime += 10
        val duration2 = stateMachine.sessionDurationMs()
        
        assertTrue(duration2 >= duration1)
    }

    @Test
    fun snapshotContainsAllFields() {
        var fakeTime = 1000L
        val stateMachine = makeMachine(clock = { fakeTime })
        
        stateMachine.transition(AuraRuntimeState.WAKE_WORD_DETECTED, "wake word")
        fakeTime += 100
        stateMachine.recordTurn("hello", "hi", "greeting", listOf("hello"))
        
        val snapshot = stateMachine.snapshot()
        
        assertEquals(AuraRuntimeState.WAKE_WORD_DETECTED, snapshot.state)
        assertEquals("wake word", snapshot.reason)
        assertTrue(snapshot.changedAtElapsedMs > 0)
        assertNotNull(snapshot.context)
        assertEquals(1, snapshot.context?.turnCount)
    }

    @Test
    fun shutdownStopsStateMachine() {
        val stateMachine = makeMachine()
        reachSpeaking(stateMachine)
        assertTrue(stateMachine.isFollowUpActive())
        
        stateMachine.shutdown()
        
        assertEquals(AuraRuntimeState.STOPPED, stateMachine.currentState())
        assertFalse(stateMachine.isFollowUpActive())
    }

    @Test
    fun followUpWindowBounds() {
        // Test that bounds constants are accessible
        assertEquals(8_000L, VoiceConversationStateMachine.DEFAULT_FOLLOW_UP_WINDOW_MS)
        assertEquals(60_000L, VoiceConversationStateMachine.MAX_FOLLOW_UP_WINDOW_MS)
        assertEquals(2_000L, VoiceConversationStateMachine.MIN_FOLLOW_UP_WINDOW_MS)
    }

    @Test
    fun transitionFromStoppedToIdle() {
        val stateMachine = makeMachine()
        
        stateMachine.shutdown()
        assertEquals(AuraRuntimeState.STOPPED, stateMachine.currentState())
        
        val snapshot = stateMachine.transition(AuraRuntimeState.IDLE, "startup")
        
        assertEquals(AuraRuntimeState.IDLE, snapshot.state)
    }

    @Test
    fun transitionFromErrorToIdle() {
        val stateMachine = makeMachine()
        
        // Use actually invalid transition: IDLE -> CANCELLED
        stateMachine.safeTransition(AuraRuntimeState.CANCELLED, "invalid")
        assertEquals(AuraRuntimeState.ERROR, stateMachine.currentState())
        
        val snapshot = stateMachine.transition(AuraRuntimeState.IDLE, "recover")
        
        assertEquals(AuraRuntimeState.IDLE, snapshot.state)
    }

    @Test
    fun transitionFromErrorToStopping() {
        val stateMachine = makeMachine()
        
        stateMachine.safeTransition(AuraRuntimeState.CANCELLED, "invalid")
        assertEquals(AuraRuntimeState.ERROR, stateMachine.currentState())
        
        val snapshot = stateMachine.transition(AuraRuntimeState.STOPPING, "shutdown")
        
        assertEquals(AuraRuntimeState.STOPPING, snapshot.state)
    }
}
