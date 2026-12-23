package `in`.diganta.aurabutler.callassistant

/**
 * The 27-second smart auto-answer timer.
 *
 * Starts when a call begins ringing and the assistant is enabled. It fires once
 * after `ringDelaySeconds` unless cancelled first because the user answered,
 * rejected, or the caller disconnected. All state transitions are explicit so the
 * timer can be unit-tested deterministically.
 */
class CallAssistantTimer(
    private val ringDelaySeconds: Int,
    private val onTimeout: () -> Unit
) {
    enum class State { IDLE, RUNNING, TRIGGERED, CANCELLED }

    @Volatile private var state: State = State.IDLE
    private var task: java.util.TimerTask? = null
    private val timer = java.util.Timer("CallAssistantTimer", true)

    val currentState: State
        get() = state

    fun start() {
        cancelLocked()
        state = State.RUNNING
        task = object : java.util.TimerTask() {
            override fun run() {
                if (state == State.RUNNING) {
                    state = State.TRIGGERED
                    onTimeout()
                }
            }
        }
        timer.schedule(task, ringDelaySeconds.toLong() * 1_000L)
    }

    /** Call when the call is answered by the user or assistant before the timer fires. */
    fun cancel() {
        cancelLocked()
        state = State.CANCELLED
        timer.cancel()
    }

    /** Call when the call transitions out of ringing (answered/rejected/disconnected) without a timeout. */
    fun stopWithoutTrigger() {
        cancelLocked()
        if (state == State.RUNNING) state = State.CANCELLED
        timer.cancel()
    }

    private fun cancelLocked() {
        task?.cancel()
        task = null
    }

    fun shutdown() {
        cancelLocked()
        timer.cancel()
    }
}
