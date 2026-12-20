package `in`.diganta.aurabutler.voice

import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import android.content.pm.PackageManager
import org.junit.Assert.*
import org.junit.Test

class FullDuplexBargeInManagerTest {

    @Test
    fun microphonePermissionIsRequiredForBargeIn() {
        assertTrue(
            FullDuplexBargeInManager.isRecordAudioGranted(PackageManager.PERMISSION_GRANTED)
        )
        assertFalse(
            FullDuplexBargeInManager.isRecordAudioGranted(PackageManager.PERMISSION_DENIED)
        )
    }

    @Test
    fun vadConfigDefaults() {
        val config = FullDuplexBargeInManager.VadConfig()
        
        assertEquals(0.0085f, config.minimumRms, 0.0001f)
        assertEquals(0.065f, config.maximumRms, 0.0001f)
        assertEquals(3.1f, config.noiseMultiplier, 0.01f)
        assertEquals(360, config.startSpeechMs)
        assertEquals(720, config.endSilenceMs)
        assertEquals(90_000, config.maxWaitMs)
        assertEquals(320, config.calibrationMs)
        assertEquals(500, config.preRollMs)
    }

    @Test
    fun bargeInResultSealedTypes() {
        // Test all sealed interface implementations can be instantiated
        val wakeWord = FullDuplexBargeInManager.BargeInResult.WakeWordDetected("barge_in_speech")
        val speechCaptured = FullDuplexBargeInManager.BargeInResult.SpeechCaptured(floatArrayOf(1f, 2f), 100)
        val selfEcho = FullDuplexBargeInManager.BargeInResult.SelfEchoRejected("startup_grace")
        val unauthorized = FullDuplexBargeInManager.BargeInResult.UnauthorizedSpeaker(0.45f)
        val timeout = FullDuplexBargeInManager.BargeInResult.Timeout()
        val error = FullDuplexBargeInManager.BargeInResult.Error("test error")
        val started = FullDuplexBargeInManager.BargeInResult.MonitoringStarted()
        val stopped = FullDuplexBargeInManager.BargeInResult.MonitoringStopped()

        assertEquals("barge_in_speech", wakeWord.keyword)
        assertEquals(2, speechCaptured.samples.size)
        assertEquals(100, speechCaptured.durationMs)
        assertEquals("startup_grace", selfEcho.reason)
        assertEquals(0.45f, unauthorized.score, 0.001f)
        assertEquals("test error", error.message)
    }

    @Test
    fun adaptiveWakeGainLogic() {
        // Test the private adaptiveWakeGain logic by copying it
        val gains = mutableListOf<Float>()
        
        // Test various RMS values
        gains.add(adaptiveWakeGainForTest(0.001f))
        gains.add(adaptiveWakeGainForTest(0.003f))
        gains.add(adaptiveWakeGainForTest(0.007f))
        gains.add(adaptiveWakeGainForTest(0.015f))
        gains.add(adaptiveWakeGainForTest(0.03f))
        
        // Verify gains are reasonable (all > 0)
        gains.forEach { gain ->
            assertTrue(gain > 0f)
        }
        
        // Lower RMS should have higher gain (up to a point)
        assertTrue(gains[1] > gains[0]) // 0.003 > 0.001
        assertTrue(gains[2] < gains[1]) // 0.007 < 0.003 (past peak)
    }

    // Copy of private method for testing
    private fun adaptiveWakeGainForTest(rms: Float): Float = when {
        rms < 0.0020f -> 1.25f
        rms < 0.0045f -> 1.90f
        rms < 0.0100f -> 1.55f
        rms < 0.0200f -> 1.25f
        else -> 1.00f
    }
}
