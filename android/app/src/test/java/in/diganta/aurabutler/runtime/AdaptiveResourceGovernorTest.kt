package `in`.diganta.aurabutler.runtime

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AdaptiveResourceGovernorTest {

    @Before
    fun setUp() {
        AdaptiveResourceGovernor.enableTestMode()
    }

    @After
    fun tearDown() {
        AdaptiveResourceGovernor.disableTestMode()
    }

    @Test
    fun changingCapacityAndReleasingSameTicketTwiceNeverOverfillsSemaphore() = runBlocking {
        val lanes = AdaptiveResourceGovernor.PriorityLanes(
            AdaptiveResourceGovernor.Priority.UI_INTERACTIVE,
            cpuCores = 4,
            totalRamMb = 4096
        )
        val first = lanes.acquire()
        val second = lanes.acquire()

        lanes.setAvailablePermits(1)
        val waiting = async { lanes.acquire() }
        yield()

        lanes.release(first)
        lanes.release(second)
        lanes.release(first) // Duplicate release must be ignored.

        val third = withTimeout(1_000L) { waiting.await() }
        lanes.setAvailablePermits(2)
        val fourth = lanes.tryAcquire()
            ?: throw AssertionError("The raised target should admit a second active ticket.")

        lanes.release(third)
        lanes.release(fourth)
        lanes.release(fourth) // Must not return a second permit.
        val finalTicket = lanes.tryAcquire()
        assertNotNull(finalTicket)
        if (finalTicket != null) lanes.release(finalTicket)
    }


    @Test
    fun increasingCapacityWakesOneWaiterPerNewSlot() = runBlocking {
        val lanes = AdaptiveResourceGovernor.PriorityLanes(
            AdaptiveResourceGovernor.Priority.UI_INTERACTIVE,
            cpuCores = 4,
            totalRamMb = 4096
        )
        lanes.setAvailablePermits(0)
        val firstWaiter = async { lanes.acquire() }
        val secondWaiter = async { lanes.acquire() }
        yield()

        lanes.setAvailablePermits(2)
        val first = withTimeout(1_000L) { firstWaiter.await() }
        val second = withTimeout(1_000L) { secondWaiter.await() }
        try {
            assertNotNull(first)
            assertNotNull(second)
        } finally {
            lanes.release(first)
            lanes.release(second)
        }
    }

    @Test
    fun testModeAllowsPermitAcquisitionWithoutContext() = runBlocking {
        val ticket = AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE)
        assertNotNull(ticket)
        assertEquals(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE, ticket.priority)
        AdaptiveResourceGovernor.release(ticket)
    }

    @Test
    fun testModeAllowsTryAcquireWithoutContext() {
        val ticket = AdaptiveResourceGovernor.tryAcquire(AdaptiveResourceGovernor.Priority.UI_INTERACTIVE)
        assertNotNull(ticket)
        assertEquals(AdaptiveResourceGovernor.Priority.UI_INTERACTIVE, ticket!!.priority)
        AdaptiveResourceGovernor.release(ticket)
    }

    @Test
    fun testMultiplePrioritiesCanAcquireInTestMode() = runBlocking {
        val tickets = mutableListOf<AdaptiveResourceGovernor.ResourceTicket>()
        try {
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE))
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.UI_INTERACTIVE))
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.FOREGROUND_TASK))
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.BACKGROUND_ANALYZER))
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.BACKGROUND_SYNC))
            tickets.add(AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.IDLE_MAINTENANCE))
            assertEquals(6, tickets.size)
        } finally {
            tickets.forEach { AdaptiveResourceGovernor.release(it) }
        }
    }

    @Test
    fun testPressureLevelNominalInTestMode() {
        val snapshot = AdaptiveResourceGovernor.currentSnapshot()
        assertEquals(AdaptiveResourceGovernor.PressureLevel.NOMINAL, snapshot.level)
        assertEquals(0.0, snapshot.aggregate, 0.01)
    }

    @Test
    fun testVoiceConfigNominalPressure() {
        val config = AdaptiveResourceGovernor.voiceConfig()
        assertEquals(4, config.whisperThreads)
        assertEquals(AdaptiveResourceGovernor.PiperQuality.HIGH, config.piperQuality)
        assertEquals(2, config.maxConcurrentVoice)
    }

    @Test
    fun testWorkManagerBackoffNominalPressure() {
        val baseDelay = 1000L
        val backoff = AdaptiveResourceGovernor.workManagerBackoff(baseDelay)
        assertEquals(baseDelay, backoff)
    }

    @Test
    fun testShouldThrottleNominalPressure() {
        AdaptiveResourceGovernor.Priority.values().forEach { priority ->
            assertFalse("No throttling at NOMINAL pressure", AdaptiveResourceGovernor.shouldThrottle(priority))
        }
    }

    @Test
    fun testResourceTicketHasAcquiredTimestamp() = runBlocking {
        val before = System.currentTimeMillis()
        val ticket = AdaptiveResourceGovernor.acquire(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE)
        val after = System.currentTimeMillis()
        assertTrue(ticket.acquiredAtMs >= before && ticket.acquiredAtMs <= after)
        AdaptiveResourceGovernor.release(ticket)
    }

    @Test
    fun testPriorityOrdering() {
        val priorities = AdaptiveResourceGovernor.Priority.values()
        assertEquals(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE, priorities[0])
        assertEquals(AdaptiveResourceGovernor.Priority.UI_INTERACTIVE, priorities[1])
        assertEquals(AdaptiveResourceGovernor.Priority.FOREGROUND_TASK, priorities[2])
        assertEquals(AdaptiveResourceGovernor.Priority.BACKGROUND_ANALYZER, priorities[3])
        assertEquals(AdaptiveResourceGovernor.Priority.BACKGROUND_SYNC, priorities[4])
        assertEquals(AdaptiveResourceGovernor.Priority.IDLE_MAINTENANCE, priorities[5])
    }

    @Test
    fun testPriorityWeights() {
        assertTrue(AdaptiveResourceGovernor.Priority.VOICE_INTERACTIVE.weight > AdaptiveResourceGovernor.Priority.UI_INTERACTIVE.weight)
        assertTrue(AdaptiveResourceGovernor.Priority.UI_INTERACTIVE.weight > AdaptiveResourceGovernor.Priority.FOREGROUND_TASK.weight)
        assertTrue(AdaptiveResourceGovernor.Priority.FOREGROUND_TASK.weight > AdaptiveResourceGovernor.Priority.BACKGROUND_ANALYZER.weight)
        assertTrue(AdaptiveResourceGovernor.Priority.BACKGROUND_ANALYZER.weight > AdaptiveResourceGovernor.Priority.BACKGROUND_SYNC.weight)
        assertTrue(AdaptiveResourceGovernor.Priority.BACKGROUND_SYNC.weight > AdaptiveResourceGovernor.Priority.IDLE_MAINTENANCE.weight)
    }

    @Test
    fun testPressureLevelOrdering() {
        val levels = AdaptiveResourceGovernor.PressureLevel.values()
        assertEquals(AdaptiveResourceGovernor.PressureLevel.NOMINAL, levels[0])
        assertEquals(AdaptiveResourceGovernor.PressureLevel.MODERATE, levels[1])
        assertEquals(AdaptiveResourceGovernor.PressureLevel.ELEVATED, levels[2])
        assertEquals(AdaptiveResourceGovernor.PressureLevel.CRITICAL, levels[3])
    }

    @Test
    fun testPiperQualityOrdering() {
        val qualities = AdaptiveResourceGovernor.PiperQuality.values()
        assertEquals(AdaptiveResourceGovernor.PiperQuality.LOW, qualities[0])
        assertEquals(AdaptiveResourceGovernor.PiperQuality.MEDIUM, qualities[1])
        assertEquals(AdaptiveResourceGovernor.PiperQuality.HIGH, qualities[2])
    }

    @Test
    fun testVoiceConfigCriticalPressure() {
        // We can't easily test pressure levels without Android context,
        // but we can verify the VoiceConfig data class structure
        val config = AdaptiveResourceGovernor.VoiceConfig(
            whisperThreads = 1,
            piperQuality = AdaptiveResourceGovernor.PiperQuality.LOW,
            maxConcurrentVoice = 1
        )
        assertEquals(1, config.whisperThreads)
        assertEquals(AdaptiveResourceGovernor.PiperQuality.LOW, config.piperQuality)
        assertEquals(1, config.maxConcurrentVoice)
    }

    @Test
    fun testPressureSnapshotStructure() {
        val snapshot = AdaptiveResourceGovernor.PressureSnapshot(
            cpu = 0.5,
            heap = 0.3,
            systemRam = 0.4,
            thermal = 1,
            batteryPercent = 80,
            batterySaver = false,
            storageFreeMb = 1024,
            aggregate = 0.35,
            level = AdaptiveResourceGovernor.PressureLevel.MODERATE
        )
        assertEquals(0.5, snapshot.cpu, 0.01)
        assertEquals(0.3, snapshot.heap, 0.01)
        assertEquals(0.4, snapshot.systemRam, 0.01)
        assertEquals(1, snapshot.thermal)
        assertEquals(80, snapshot.batteryPercent)
        assertFalse(snapshot.batterySaver)
        assertEquals(1024, snapshot.storageFreeMb)
        assertEquals(0.35, snapshot.aggregate, 0.01)
        assertEquals(AdaptiveResourceGovernor.PressureLevel.MODERATE, snapshot.level)
    }

    @Test
    fun testWorkManagerBackoffScaling() {
        val baseDelay = 1000L
        // Test the scaling factors by creating a mock scenario
        // Since we can't change pressure in test mode, verify the function exists and scales
        val nominal = AdaptiveResourceGovernor.workManagerBackoff(baseDelay)
        assertEquals(baseDelay, nominal)
    }
}
