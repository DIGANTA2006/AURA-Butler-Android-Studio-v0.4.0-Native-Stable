package `in`.diganta.aurabutler.callassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class CallAssistantTimerTest {

    @Test
    fun timerStartsInRunningState() {
        var fired = false
        val timer = CallAssistantTimer(1) { fired = true }
        assertEquals(CallAssistantTimer.State.IDLE, timer.currentState)
        timer.start()
        assertEquals(CallAssistantTimer.State.RUNNING, timer.currentState)
        assertFalse(fired)
        timer.shutdown()
    }

    @Test
    fun timerFiresAfterDelay() {
        var fired = false
        val timer = CallAssistantTimer(1) { fired = true }
        timer.start()
        TimeUnit.MILLISECONDS.sleep(1_100)
        assertTrue(fired)
        assertEquals(CallAssistantTimer.State.TRIGGERED, timer.currentState)
        timer.shutdown()
    }

    @Test
    fun cancelBeforeTimeoutPreventsTrigger() {
        var fired = false
        val timer = CallAssistantTimer(1) { fired = true }
        timer.start()
        timer.cancel()
        assertEquals(CallAssistantTimer.State.CANCELLED, timer.currentState)
        TimeUnit.MILLISECONDS.sleep(1_100)
        assertFalse(fired)
        timer.shutdown()
    }

    @Test
    fun stopWithoutTriggerLeavesCancelledWhenRunning() {
        var fired = false
        val timer = CallAssistantTimer(1) { fired = true }
        timer.start()
        timer.stopWithoutTrigger()
        assertEquals(CallAssistantTimer.State.CANCELLED, timer.currentState)
        TimeUnit.MILLISECONDS.sleep(1_100)
        assertFalse(fired)
        timer.shutdown()
    }

    @Test
    fun reusingTimerAfterCancelStartsFresh() {
        var fires = 0
        val timer = CallAssistantTimer(1) { fires++ }
        timer.start()
        TimeUnit.MILLISECONDS.sleep(1_100)
        assertEquals(1, fires)
        timer.cancel()
        timer.start()
        TimeUnit.MILLISECONDS.sleep(1_100)
        assertEquals(2, fires)
        timer.shutdown()
    }
}
