package `in`.diganta.aurabutler.callassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class CallReceiveStateMachineTest {

    @Test
    fun initialStateIsRinging() {
        val machine = CallReceiveStateMachine("call-1")
        assertEquals(CallReceiveState.RINGING, machine.currentState)
    }

    @Test
    fun normalConnectReachesConnectedThenEnded() {
        val transitions = mutableListOf<CallReceiveTransition>()
        val machine = CallReceiveStateMachine("call-1", onTransition = { transitions += it })

        machine.onAcceptRequested()
        assertEquals(CallReceiveState.ANSWER_REQUESTED, machine.currentState)

        machine.onOffhook()
        assertEquals(CallReceiveState.CONNECTED, machine.currentState)

        machine.onCallEnded()
        assertEquals(CallReceiveState.ENDED, machine.currentState)

        assertEquals(3, transitions.size)
        assertEquals(CallReceiveState.RINGING, transitions[0].from)
        assertEquals(CallReceiveState.ANSWER_REQUESTED, transitions[0].to)
        assertEquals(CallReceiveState.ANSWER_REQUESTED, transitions[1].from)
        assertEquals(CallReceiveState.CONNECTED, transitions[1].to)
        assertEquals(CallReceiveState.CONNECTED, transitions[2].from)
        assertEquals(CallReceiveState.ENDED, transitions[2].to)
        transitions.forEach { assertEquals("call-1", it.callId) }
    }

    @Test
    fun offhookWithinFourSecondsConnects() {
        var now = 1000L
        val machine = CallReceiveStateMachine(
            callId = "call-1",
            connectTimeoutMs = 4000,
            nowMillis = { now },
        )
        machine.onAcceptRequested() // t=1000
        now = 4999L // 3999 ms elapsed
        machine.onOffhook()
        assertEquals(CallReceiveState.CONNECTED, machine.currentState)
    }

    @Test
    fun offhookAtExactlyFourSecondsConnects() {
        var now = 1000L
        val machine = CallReceiveStateMachine(
            callId = "call-1",
            connectTimeoutMs = 4000,
            nowMillis = { now },
        )
        machine.onAcceptRequested() // t=1000
        now = 5000L // exactly 4000 ms elapsed
        machine.onOffhook()
        assertEquals(CallReceiveState.CONNECTED, machine.currentState)
    }

    @Test
    fun offhookAfterFourSecondsDoesNotConnect() {
        var now = 1000L
        val machine = CallReceiveStateMachine(
            callId = "call-1",
            connectTimeoutMs = 4000,
            nowMillis = { now },
        )
        machine.onAcceptRequested() // t=1000
        now = 5001L // 4001 ms elapsed
        machine.onOffhook()
        assertEquals(CallReceiveState.ANSWER_REQUESTED, machine.currentState)
        machine.onConnectTimeout()
        assertEquals(CallReceiveState.ANSWER_FAILED, machine.currentState)
    }

    @Test
    fun acceptSecurityExceptionReachesAnswerFailed() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onAcceptRequested()
        assertEquals(CallReceiveState.ANSWER_REQUESTED, machine.currentState)
        machine.onAcceptSecurityException()
        assertEquals(CallReceiveState.ANSWER_FAILED, machine.currentState)
    }

    @Test
    fun callerHangsUpWhileRingingReachesEndedUnanswered() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onCallEnded()
        assertEquals(CallReceiveState.ENDED_UNANSWERED, machine.currentState)
    }

    @Test
    fun callerHangsUpWhileAnswerRequestedIsEndedUnanswered() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onAcceptRequested()
        machine.onCallEnded()
        assertEquals(CallReceiveState.ENDED_UNANSWERED, machine.currentState)
    }

    @Test
    fun manualAnswerReachesManualAnswer() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onManualAnswer()
        assertEquals(CallReceiveState.MANUAL_ANSWER, machine.currentState)
    }

    @Test
    fun offhookWhileRingingIsManualAnswer() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onOffhook()
        assertEquals(CallReceiveState.MANUAL_ANSWER, machine.currentState)
    }

    @Test
    fun connectTimeoutOnlyFailsFromAnswerRequested() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onConnectTimeout() // from RINGING, ignored
        assertEquals(CallReceiveState.RINGING, machine.currentState)
    }

    @Test
    fun securityExceptionOnlyFailsFromAnswerRequested() {
        val machine = CallReceiveStateMachine("call-1")
        machine.onAcceptSecurityException() // from RINGING, ignored
        assertEquals(CallReceiveState.RINGING, machine.currentState)
    }

    @Test
    fun transitionsAreLoggedWithCallIdAndTimestamp() {
        var now = 1000L
        val transitions = mutableListOf<CallReceiveTransition>()
        val machine = CallReceiveStateMachine(
            callId = "call-42",
            connectTimeoutMs = 4000,
            nowMillis = { now },
            onTransition = { transitions += it },
        )
        machine.onAcceptRequested()
        now = 2000L
        machine.onOffhook()
        now = 3000L
        machine.onCallEnded()

        assertEquals(3, transitions.size)
        assertEquals("call-42", transitions[0].callId)
        assertEquals(1000L, transitions[0].timestampMillis)
        assertEquals(2000L, transitions[1].timestampMillis)
        assertEquals(3000L, transitions[2].timestampMillis)
    }

    @Test
    fun timeInStateMsReflectsClock() {
        var now = 1000L
        val machine = CallReceiveStateMachine(
            callId = "call-1",
            nowMillis = { now },
        )
        assertEquals(0L, machine.timeInStateMs)
        now = 1500L
        assertEquals(500L, machine.timeInStateMs)
    }
}
