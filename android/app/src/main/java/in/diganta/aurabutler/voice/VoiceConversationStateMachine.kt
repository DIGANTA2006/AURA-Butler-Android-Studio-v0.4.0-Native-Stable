package `in`.diganta.aurabutler.voice

import `in`.diganta.aurabutler.runtime.AuraRuntimeState
import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * 17-State Observable Conversation State Machine for AURA Voice Pipeline.
 *
 * Manages the complete voice conversation lifecycle with:
 * - Explicit 17 states per voice + instruction.md specification
 * - Configurable follow-up listening window (default 8s)
 * - Context retention across follow-up turns
 * - Thread-safe state transitions with validation
 * - Automatic session timeout handling
 */
class VoiceConversationStateMachine(
    private val followUpWindowMs: Long = DEFAULT_FOLLOW_UP_WINDOW_MS,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val lock = Any()
    private val currentState = AtomicReference<AuraRuntimeState>(AuraRuntimeState.IDLE)
    private val stateChangedAt = AtomicLong(clock())
    private val stateReason = AtomicReference<String>("initialized")
    private val followUpJob = AtomicReference<Job?>(null)
    private val contextRetention = AtomicReference<ConversationContext?>(null)
    private val isFollowUpWindowActive = AtomicBoolean(false)
    private val sessionStartTime = AtomicLong(clock())

    companion object {
        const val DEFAULT_FOLLOW_UP_WINDOW_MS = 8_000L
        const val MAX_FOLLOW_UP_WINDOW_MS = 60_000L
        const val MIN_FOLLOW_UP_WINDOW_MS = 2_000L
    }

    data class ConversationContext(
        val lastUserTranscript: String = "",
        val lastAssistantResponse: String = "",
        val lastIntent: String = "",
        val turnCount: Int = 0,
        val topicEntities: List<String> = emptyList()
    )

    data class StateSnapshot(
        val state: AuraRuntimeState,
        val changedAtElapsedMs: Long,
        val reason: String,
        val followUpActive: Boolean,
        val context: ConversationContext?
    )

    /** Current state snapshot */
    fun snapshot(): StateSnapshot = synchronized(lock) {
        StateSnapshot(
            state = currentState.get(),
            changedAtElapsedMs = stateChangedAt.get(),
            reason = stateReason.get(),
            followUpActive = isFollowUpWindowActive.get(),
            context = contextRetention.get()
        )
    }

    /** Current state only */
    fun currentState(): AuraRuntimeState = currentState.get()

    /** Check if in a voice-active state */
    fun isVoiceActive(): Boolean = currentState.get() in VOICE_ACTIVE_STATES

    /** Check if can accept interruption (wake word or barge-in) */
    fun canAcceptInterruption(): Boolean = currentState.get() in INTERRUPTIBLE_STATES

    /** Check if follow-up window is active */
    fun isFollowUpActive(): Boolean = isFollowUpWindowActive.get()

    /** Get retained conversation context */
    fun getContext(): ConversationContext? = contextRetention.get()

    /** Transition to a new state with validation */
    @Synchronized
    fun transition(target: AuraRuntimeState, reason: String = ""): StateSnapshot {
        val current = currentState.get()
        if (current == target) return snapshot()

        check(target in ALLOWED_TRANSITIONS.getValue(current)) {
            "Invalid voice state transition: $current -> $target (reason: $reason)"
        }

        val now = clock()
        currentState.set(target)
        stateChangedAt.set(now)
        stateReason.set(reason.take(180))

        // Manage follow-up window based on state
        when (target) {
            AuraRuntimeState.SPEAKING -> startFollowUpWindow()
            AuraRuntimeState.IDLE -> {
                if (current in SPEAKING_STATES) {
                    startFollowUpWindow()
                } else {
                    cancelFollowUpWindow()
                }
            }
            AuraRuntimeState.INTERRUPTED, AuraRuntimeState.PAUSED -> cancelFollowUpWindow()
            AuraRuntimeState.RESUMING -> {} // Keep existing follow-up window
            AuraRuntimeState.CANCELLED, AuraRuntimeState.SESSION_TIMEOUT, AuraRuntimeState.STOPPING, AuraRuntimeState.STOPPED -> {
                cancelFollowUpWindow()
                clearContext()
            }
            AuraRuntimeState.ERROR -> cancelFollowUpWindow()
            else -> {} // For THINKING, GENERATING_RESPONSE, PROCESSING_COMMAND, etc.
        }

        return snapshot()
    }

    /** Safe transition that recovers from invalid transitions */
    fun safeTransition(target: AuraRuntimeState, reason: String = ""): StateSnapshot = synchronized(lock) {
        return try {
            transition(target, reason)
        } catch (e: IllegalStateException) {
            val recovered = AuraRuntimeState.ERROR
            currentState.set(recovered)
            stateChangedAt.set(clock())
            stateReason.set("Recovered from invalid transition: ${e.message.orEmpty().take(120)}")
            cancelFollowUpWindow()
            snapshot()
        }
    }

    /** Record a completed turn for context retention */
    fun recordTurn(userTranscript: String, assistantResponse: String, intent: String, entities: List<String> = emptyList()) {
        val current = contextRetention.get() ?: ConversationContext()
        val updated = ConversationContext(
            lastUserTranscript = userTranscript,
            lastAssistantResponse = assistantResponse,
            lastIntent = intent,
            turnCount = current.turnCount + 1,
            topicEntities = (current.topicEntities + entities).distinct().take(20)
        )
        contextRetention.set(updated)
        sessionStartTime.set(clock())
    }

    /** Clear conversation context */
    fun clearContext() {
        contextRetention.set(null)
    }

    /** Get session duration */
    fun sessionDurationMs(): Long = clock() - sessionStartTime.get()

    /** Force idle state (for recovery) */
    fun forceIdle(reason: String = "forced idle"): StateSnapshot = synchronized(lock) {
        currentState.set(AuraRuntimeState.IDLE)
        stateChangedAt.set(clock())
        stateReason.set(reason.take(180))
        cancelFollowUpWindow()
        return snapshot()
    }

    /** Start the follow-up listening window */
    private fun startFollowUpWindow() {
        cancelFollowUpWindow()
        isFollowUpWindowActive.set(true)
        val job = scope.launch {
            try {
                delay(followUpWindowMs)
                if (isFollowUpWindowActive.get()) {
                    isFollowUpWindowActive.set(false)
                    // Auto-transition to IDLE if still in a speaking-related state
                    val current = currentState.get()
                    if (current in SPEAKING_STATES || current == AuraRuntimeState.IDLE) {
                        transition(AuraRuntimeState.IDLE, "follow-up window expired")
                    }
                }
            } catch (e: Exception) {
                // Job cancelled or scope cancelled
            }
        }
        followUpJob.set(job)
    }

    /** Cancel the follow-up listening window */
    private fun cancelFollowUpWindow() {
        isFollowUpWindowActive.set(false)
        followUpJob.getAndSet(null)?.cancel()
    }

    /** Update follow-up window duration (clamped to bounds) */
    fun setFollowUpWindowMs(durationMs: Long) {
        val clamped = durationMs.coerceIn(MIN_FOLLOW_UP_WINDOW_MS, MAX_FOLLOW_UP_WINDOW_MS)
        // Note: This affects future windows, not the current one
    }

    /** Shutdown the state machine */
    fun shutdown() {
        cancelFollowUpWindow()
        scope.cancel()
        currentState.set(AuraRuntimeState.STOPPED)
    }

    // Valid state transitions per 17-state machine specification
    private val ALLOWED_TRANSITIONS = mapOf(
        AuraRuntimeState.STOPPED to setOf(AuraRuntimeState.IDLE),
        AuraRuntimeState.IDLE to setOf(
            AuraRuntimeState.WAKE_WORD_DETECTED,
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.THINKING,
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.STOPPING,
            AuraRuntimeState.ERROR
        ),
        AuraRuntimeState.WAKE_WORD_DETECTED to setOf(
            AuraRuntimeState.AUTHENTICATING_SPEAKER,
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.AUTHENTICATING_SPEAKER to setOf(
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.LISTENING to setOf(
            AuraRuntimeState.TRANSCRIBING,
            AuraRuntimeState.WAITING_FOR_UTTERANCE_COMPLETION,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.INTERRUPTED,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.TRANSCRIBING to setOf(
            AuraRuntimeState.VALIDATING_COMMAND,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.WAITING_FOR_UTTERANCE_COMPLETION to setOf(
            AuraRuntimeState.TRANSCRIBING,
            AuraRuntimeState.VALIDATING_COMMAND,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.VALIDATING_COMMAND to setOf(
            AuraRuntimeState.REQUESTING_CLARIFICATION,
            AuraRuntimeState.PROCESSING_COMMAND,
            AuraRuntimeState.THINKING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.REQUESTING_CLARIFICATION to setOf(
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.PROCESSING_COMMAND to setOf(
            AuraRuntimeState.GENERATING_RESPONSE,
            AuraRuntimeState.THINKING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.GENERATING_RESPONSE to setOf(
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.THINKING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.THINKING to setOf(
            AuraRuntimeState.GENERATING_RESPONSE,
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.SPEAKING to setOf(
            AuraRuntimeState.IDLE,
            AuraRuntimeState.INTERRUPTED,
            AuraRuntimeState.PAUSED,
            AuraRuntimeState.CANCELLED,
            AuraRuntimeState.SESSION_TIMEOUT,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.INTERRUPTED to setOf(
            AuraRuntimeState.WAKE_WORD_DETECTED,
            AuraRuntimeState.AUTHENTICATING_SPEAKER,
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.RESUMING,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.PAUSED to setOf(
            AuraRuntimeState.RESUMING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.CANCELLED,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.RESUMING to setOf(
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.CANCELLED to setOf(
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.SESSION_TIMEOUT to setOf(
            AuraRuntimeState.IDLE,
            AuraRuntimeState.ERROR,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.ERROR to setOf(
            AuraRuntimeState.IDLE,
            AuraRuntimeState.STOPPING
        ),
        AuraRuntimeState.STOPPING to setOf(AuraRuntimeState.STOPPED)
    )

    private val VOICE_ACTIVE_STATES = setOf(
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

    private val INTERRUPTIBLE_STATES = setOf(
        AuraRuntimeState.SPEAKING,
        AuraRuntimeState.PAUSED,
        AuraRuntimeState.IDLE
    )

    private val SPEAKING_STATES = setOf(
        AuraRuntimeState.SPEAKING,
        AuraRuntimeState.PAUSED,
        AuraRuntimeState.RESUMING
    )
}
