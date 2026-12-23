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
    init {
        require(ringDelaySeconds >= 0) { "ringDelaySeconds must not be negative" }
    }

    enum class State { IDLE, RUNNING, TRIGGERED, CANCELLED }

    @Volatile private var state: State = State.IDLE
    private var task: java.util.TimerTask? = null
    private var timer = java.util.Timer("CallAssistantTimer", true)
    private var timerActive = true
    private var shutdown = false

    val currentState: State
        get() = state

    @Synchronized
    fun start() {
        if (shutdown) return
        cancelLocked()
        ensureTimerAvailable()
        state = State.RUNNING
        task = object : java.util.TimerTask() {
            override fun run() {
                fireIfRunning()
            }
        }
        timer.schedule(task, ringDelaySeconds.toLong() * 1_000L)
    }

    /** Call when the call is answered by the user or assistant before the timer fires. */
    @Synchronized
    fun cancel() {
        cancelLocked()
        state = State.CANCELLED
        timer.cancel()
        timerActive = false
    }

    /** Call when the call transitions out of ringing (answered/rejected/disconnected) without a timeout. */
    @Synchronized
    fun stopWithoutTrigger() {
        cancelLocked()
        if (state == State.RUNNING || state == State.IDLE) state = State.CANCELLED
        timer.cancel()
        timerActive = false
    }

    @Synchronized
    private fun cancelLocked() {
        task?.cancel()
        task = null
    }

    @Synchronized
    private fun fireIfRunning() {
        if (state == State.RUNNING) {
            state = State.TRIGGERED
            onTimeout()
        }
    }

    private fun ensureTimerAvailable() {
        if (!timerActive) {
            timer = java.util.Timer("CallAssistantTimer", true)
            timerActive = true
        }
    }

    @Synchronized
    fun shutdown() {
        cancelLocked()
        timer.cancel()
        timerActive = false
        shutdown = true
        state = State.CANCELLED
    }
}
