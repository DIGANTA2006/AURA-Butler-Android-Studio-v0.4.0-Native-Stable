package `in`.diganta.aurabutler.callassistant

/**
 * Plain-Kotlin state machine for inbound call receive.
 *
 * States:
 *   RINGING           - call is ringing, no answer attempted yet
 *   ANSWER_REQUESTED  - AURA asked Telecom to accept the call
 *   CONNECTED         - OFFHOOK reported within the connect timeout
 *   ENDED             - call ended after connecting
 *   ANSWER_FAILED     - accept timed out or threw
 *   MANUAL_ANSWER     - the user answered themselves; AURA steps aside
 *   ENDED_UNANSWERED  - call ended before anyone answered
 *
 * No Android imports: this runs on the JVM in unit tests.
 */
class CallReceiveStateMachine(
    private val callId: String,
    private val connectTimeoutMs: Long = 4000,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val onTransition: (CallReceiveTransition) -> Unit = { }
) {

    @Volatile private var state: CallReceiveState = CallReceiveState.RINGING
    @Volatile private var stateEnteredAtMillis: Long = nowMillis()

    val currentState: CallReceiveState
        get() = state

    val currentStateName: String
        get() = state.name

    val timeInStateMs: Long
        get() = nowMillis() - stateEnteredAtMillis

    /**
     * Call starts ringing. Always resets to RINGING.
     */
    fun onRing() {
        transitionTo(CallReceiveState.RINGING)
    }

    /**
     * AURA asked Telecom to accept (acceptRingingCall). Only valid from RINGING.
     */
    fun onAcceptRequested() {
        if (state == CallReceiveState.RINGING) {
            transitionTo(CallReceiveState.ANSWER_REQUESTED)
        }
    }

    /**
     * Telecom reported OFFHOOK for this call.
     * - From ANSWER_REQUESTED: CONNECTED if within connect timeout, else stays ANSWER_REQUESTED.
     * - From RINGING: user answered manually -> MANUAL_ANSWER.
     * - From any other state: ignored.
     */
    fun onOffhook() {
        when (state) {
            CallReceiveState.ANSWER_REQUESTED -> {
                if (timeInStateMs <= connectTimeoutMs) {
                    transitionTo(CallReceiveState.CONNECTED)
                }
                // else: too late, stay in ANSWER_REQUESTED (connectTimeout() will fail it)
            }
            CallReceiveState.RINGING -> {
                transitionTo(CallReceiveState.MANUAL_ANSWER)
            }
            else -> Unit
        }
    }

    /**
     * The call ended (telecom reported IDLE / call destroyed).
     */
    fun onCallEnded() {
        when (state) {
            CallReceiveState.RINGING,
            CallReceiveState.ANSWER_REQUESTED -> transitionTo(CallReceiveState.ENDED_UNANSWERED)
            CallReceiveState.CONNECTED,
            CallReceiveState.MANUAL_ANSWER,
            CallReceiveState.ENDED_UNANSWERED,
            CallReceiveState.ANSWER_FAILED,
            CallReceiveState.ENDED -> transitionTo(CallReceiveState.ENDED)
        }
    }

    /**
     * The user manually answered (picked up before AURA). Only valid from RINGING.
     */
    fun onManualAnswer() {
        if (state == CallReceiveState.RINGING) {
            transitionTo(CallReceiveState.MANUAL_ANSWER)
        }
    }

    /**
     * Connect watchdog fired: OFFHOOK never arrived within the timeout.
     * Only valid from ANSWER_REQUESTED.
     */
    fun onConnectTimeout() {
        if (state == CallReceiveState.ANSWER_REQUESTED) {
            transitionTo(CallReceiveState.ANSWER_FAILED)
        }
    }

    /**
     * acceptRingingCall threw (e.g. SecurityException). Only valid from ANSWER_REQUESTED.
     */
    fun onAcceptSecurityException() {
        if (state == CallReceiveState.ANSWER_REQUESTED) {
            transitionTo(CallReceiveState.ANSWER_FAILED)
        }
    }

    /** True if the connect timeout has elapsed since entering ANSWER_REQUESTED. */
    fun connectTimeoutElapsed(): Boolean =
        state == CallReceiveState.ANSWER_REQUESTED && timeInStateMs > connectTimeoutMs

    private fun transitionTo(next: CallReceiveState) {
        val from = state
        if (from == next) return
        state = next
        stateEnteredAtMillis = nowMillis()
        onTransition(CallReceiveTransition(callId = callId, from = from, to = next, timestampMillis = stateEnteredAtMillis))
    }
}

/** The stable set of call-receive states. */
enum class CallReceiveState {
    RINGING,
    ANSWER_REQUESTED,
    CONNECTED,
    ENDED,
    ANSWER_FAILED,
    MANUAL_ANSWER,
    ENDED_UNANSWERED
}

/** A single state transition, emitted for logging. */
data class CallReceiveTransition(
    val callId: String,
    val from: CallReceiveState,
    val to: CallReceiveState,
    val timestampMillis: Long
)
