package `in`.diganta.aurabutler.runtime

import android.os.SystemClock

/**
 * 17-State Observable Conversation State Machine for AURA Voice Pipeline.
 *
 * States follow the specification from voice + instruction.md:
 * IDLE, WAKE_WORD_DETECTED, AUTHENTICATING_SPEAKER, LISTENING, TRANSCRIBING,
 * WAITING_FOR_UTTERANCE_COMPLETION, VALIDATING_COMMAND, REQUESTING_CLARIFICATION,
 * PROCESSING_COMMAND, GENERATING_RESPONSE, SPEAKING, INTERRUPTED, PAUSED,
 * RESUMING, CANCELLED, SESSION_TIMEOUT, ERROR
 *
 * Additional operational states: STOPPED, STOPPING, THINKING (non-voice processing)
 */
enum class AuraRuntimeState {
    STOPPED,
    IDLE,
    WAKE_WORD_DETECTED,
    AUTHENTICATING_SPEAKER,
    LISTENING,
    TRANSCRIBING,
    WAITING_FOR_UTTERANCE_COMPLETION,
    VALIDATING_COMMAND,
    REQUESTING_CLARIFICATION,
    PROCESSING_COMMAND,
    GENERATING_RESPONSE,
    THINKING,
    SPEAKING,
    INTERRUPTED,
    PAUSED,
    RESUMING,
    CANCELLED,
    SESSION_TIMEOUT,
    ERROR,
    STOPPING
}

data class AuraRuntimeSnapshot(
    val state: AuraRuntimeState,
    val changedAtElapsedMs: Long,
    val reason: String
)

object AuraRuntimeStateMachine {
    private val lock = Any()

    @Volatile
    private var snapshot = AuraRuntimeSnapshot(
        state = AuraRuntimeState.STOPPED,
        changedAtElapsedMs = SystemClock.elapsedRealtime(),
        reason = "created"
    )

    // Valid state transitions per the 17-state machine specification + operational states
    private val allowed = mapOf(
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

    fun current(): AuraRuntimeSnapshot = snapshot

    fun transition(
        target: AuraRuntimeState,
        reason: String = ""
    ): AuraRuntimeSnapshot = synchronized(lock) {
        val current = snapshot.state
        if (current == target) return@synchronized snapshot

        check(target in allowed.getValue(current)) {
            "Invalid AURA state transition: $current -> $target"
        }

        AuraRuntimeSnapshot(
            state = target,
            changedAtElapsedMs = SystemClock.elapsedRealtime(),
            reason = reason.take(180)
        ).also { snapshot = it }
    }

    fun safeTransition(
        target: AuraRuntimeState,
        reason: String = ""
    ): AuraRuntimeSnapshot = synchronized(lock) {
        runCatching { transition(target, reason) }
            .getOrElse {
                AuraRuntimeSnapshot(
                    state = AuraRuntimeState.ERROR,
                    changedAtElapsedMs = SystemClock.elapsedRealtime(),
                    reason = "Recovered from invalid transition: ${it.message.orEmpty().take(120)}"
                ).also { recovered -> snapshot = recovered }
            }
    }

    fun forceIdle(reason: String): AuraRuntimeSnapshot = synchronized(lock) {
        AuraRuntimeSnapshot(
            state = AuraRuntimeState.IDLE,
            changedAtElapsedMs = SystemClock.elapsedRealtime(),
            reason = reason.take(180)
        ).also { snapshot = it }
    }

    /**
     * Finish an older turn without clobbering a newer microphone/listening state.
     * This closes a race where a response ending at the same instant as a new
     * wake event could reset LISTENING back to IDLE.
     */
    fun forceIdleUnlessListening(reason: String): AuraRuntimeSnapshot = synchronized(lock) {
        if (snapshot.state in setOf(
            AuraRuntimeState.LISTENING,
            AuraRuntimeState.WAKE_WORD_DETECTED,
            AuraRuntimeState.AUTHENTICATING_SPEAKER,
            AuraRuntimeState.TRANSCRIBING,
            AuraRuntimeState.WAITING_FOR_UTTERANCE_COMPLETION,
            AuraRuntimeState.VALIDATING_COMMAND,
            AuraRuntimeState.REQUESTING_CLARIFICATION
        )) return@synchronized snapshot
        AuraRuntimeSnapshot(
            state = AuraRuntimeState.IDLE,
            changedAtElapsedMs = SystemClock.elapsedRealtime(),
            reason = reason.take(180)
        ).also { snapshot = it }
    }

    fun startIfNeeded(reason: String = "runtime started"): AuraRuntimeSnapshot = synchronized(lock) {
        if (snapshot.state == AuraRuntimeState.STOPPED) {
            snapshot = AuraRuntimeSnapshot(
                AuraRuntimeState.IDLE,
                SystemClock.elapsedRealtime(),
                reason.take(180)
            )
        }
        snapshot
    }

    /** Check if we're in a voice-active state (listening/processing/speaking) */
    fun isVoiceActive(): Boolean = synchronized(lock) {
        snapshot.state in setOf(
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
    }

    /** Check if we can accept a new wake word or barge-in */
    fun canAcceptInterruption(): Boolean = synchronized(lock) {
        snapshot.state in setOf(
            AuraRuntimeState.SPEAKING,
            AuraRuntimeState.PAUSED,
            AuraRuntimeState.IDLE
        )
    }
}
