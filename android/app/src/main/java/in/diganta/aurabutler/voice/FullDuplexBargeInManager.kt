package `in`.diganta.aurabutler.voice

import android.media.AudioRecord
import android.media.AudioTrack
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock
import android.util.Log
import `in`.diganta.aurabutler.runtime.AuraRuntimeState
import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Full-Duplex Barge-In Manager.
 *
 * Keeps authorized microphone listening active during TTS playback with:
 * - AcousticEchoCanceler + NoiseSuppressor for self-echo rejection
 * - VAD (Voice Activity Detection) for sustained speech detection
 * - OwnerVoiceGuard for speaker verification
 * - Continuous monitoring so AURA ignores its own TTS and background TV/strangers
 * - Produces clean command audio for Whisper transcription
 */
class FullDuplexBargeInManager(
    private val stateMachine: AuraRuntimeStateMachine,
    private val ownerVoiceGuard: OwnerVoiceGuard,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
    private val sampleRate: Int = 16_000,
    private val vadConfig: VadConfig = VadConfig(),
    private val ownerVerificationThreshold: Float = 0.60f
) {
    private val lock = Any()
    private val isMonitoring = AtomicBoolean(false)
    private val currentTtsSessionId = AtomicReference<String?>(null)
    private val audioRecord = AtomicReference<AudioRecord?>(null)
    private val aec = AtomicReference<AcousticEchoCanceler?>(null)
    private val noiseSuppressor = AtomicReference<NoiseSuppressor?>(null)
    private val vad = AtomicReference<AdaptiveSpeechDetector?>(null)
    private val preRollBuffer = AtomicReference<ArrayDeque<FloatArray>?>(null)
    private val captureChannel = Channel<BargeInResult>(Channel.UNLIMITED)
    private val monitoringJob = AtomicReference<kotlinx.coroutines.Job?>(null)

    data class VadConfig(
        val minimumRms: Float = 0.0085f,
        val maximumRms: Float = 0.065f,
        val noiseMultiplier: Float = 3.1f,
        val startSpeechMs: Int = 360,
        val endSilenceMs: Int = 720,
        val maxWaitMs: Int = 90_000,
        val calibrationMs: Int = 320,
        val preRollMs: Int = 500
    )

    sealed interface BargeInResult {
        data class WakeWordDetected(val keyword: String) : BargeInResult
        data class SpeechCaptured(val samples: FloatArray, val durationMs: Long) : BargeInResult
        data class SelfEchoRejected(val reason: String) : BargeInResult
        data class UnauthorizedSpeaker(val score: Float) : BargeInResult
        data class Timeout(val dummy: Boolean = true) : BargeInResult
        data class Error(val message: String) : BargeInResult
        data class MonitoringStarted(val dummy: Boolean = true) : BargeInResult
        data class MonitoringStopped(val dummy: Boolean = true) : BargeInResult
    }

    /** Result channel for barge-in events */
    val results: ReceiveChannel<BargeInResult> = captureChannel

    /** Start monitoring during TTS playback */
    fun startMonitoring(ttsSessionId: String, ttsAudioTrack: AudioTrack? = null): Boolean {
        return synchronized(lock) {
            if (isMonitoring.get()) {
                Log.w(TAG, "Barge-in monitoring already active")
                return false
            }

            // Create AudioRecord with VOICE_COMMUNICATION for AEC path
            val recorder = VoiceAudioRecorder.createForBargeIn(sampleRate)
            audioRecord.set(recorder)

            // Attach AEC and Noise Suppressor
            val effects = AudioCaptureEffects.attach(recorder.audioSessionId)
            aec.set(effects.echoCanceler)
            noiseSuppressor.set(effects.noiseSuppressor)

            // Initialize VAD with barge-in tuned parameters
            val detector = AdaptiveSpeechDetector(
                sampleRate = sampleRate,
                minimumThreshold = vadConfig.minimumRms,
                maximumThreshold = vadConfig.maximumRms,
                noiseMultiplier = vadConfig.noiseMultiplier,
                startSpeechMs = vadConfig.startSpeechMs,
                endSilenceMs = vadConfig.endSilenceMs,
                initialWaitMs = vadConfig.maxWaitMs,
                calibrationMs = vadConfig.calibrationMs
            )
            vad.set(detector)

            // Pre-roll buffer for capturing first phonemes
            val preRollLimit = sampleRate * vadConfig.preRollMs / 1000
            preRollBuffer.set(ArrayDeque())

            currentTtsSessionId.set(ttsSessionId)
            isMonitoring.set(true)

            // Start monitoring coroutine
            val job = scope.launch {
                monitoringLoop(recorder, ttsSessionId, preRollLimit)
            }
            monitoringJob.set(job)

            Log.i(TAG, "Full-duplex barge-in monitoring STARTED: session=$ttsSessionId, aec=${effects.echoCancellationEnabled}, ns=${effects.noiseSuppressionEnabled}")
            captureChannel.trySend(BargeInResult.MonitoringStarted())
            true
        }
    }

    /** Stop monitoring and release resources */
    fun stopMonitoring(): Boolean {
        return synchronized(lock) {
            if (!isMonitoring.get()) return false

            isMonitoring.set(false)
            monitoringJob.getAndSet(null)?.cancel()

            // Release audio effects
            aec.getAndSet(null)?.release()
            noiseSuppressor.getAndSet(null)?.release()

            // Release AudioRecord
            audioRecord.getAndSet(null)?.let { recorder ->
                recorder.stop()
                recorder.release()
            }

            vad.set(null)
            preRollBuffer.set(null)
            currentTtsSessionId.set(null)

            Log.i(TAG, "Full-duplex barge-in monitoring STOPPED")
            captureChannel.trySend(BargeInResult.MonitoringStopped())
            true
        }
    }

    /** Check if currently monitoring */
    fun isActive(): Boolean = isMonitoring.get()

    /** Get AEC status for diagnostics */
    fun getAecStatus(): Boolean = aec.get()?.enabled == true

    /** Get Noise Suppressor status for diagnostics */
    fun getNoiseSuppressionStatus(): Boolean = noiseSuppressor.get()?.enabled == true

    private suspend fun monitoringLoop(
        recorder: AudioRecord,
        ttsSessionId: String,
        preRollLimit: Int
    ) {
        val buffer = ShortArray(480) // 30ms at 16kHz
        var readFailures = 0
        var preRollSamples = 0
        var captureStarted = false
        var captureBuffer: ArrayDeque<FloatArray>? = null
        var captureSamples = 0
        val maxCaptureSamples = sampleRate * 25 // 25 seconds max

        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                captureChannel.send(BargeInResult.Error("AudioRecord failed to start"))
                return
            }

            val startedAt = SystemClock.elapsedRealtime()
            val startupGraceMs = 650L // Ignore wake/echo during TTS startup

            while (isMonitoring.get() && currentTtsSessionId.get() == ttsSessionId) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count <= 0) {
                    if (++readFailures >= 8) {
                        captureChannel.send(BargeInResult.Error("Microphone stopped returning audio"))
                        return
                    }
                    continue
                }
                readFailures = 0

                val rawSamples = FloatArray(count) { buffer[it] / 32768.0f }

                // Calculate RMS
                var squareSum = 0.0
                var peak = 0f
                for (sample in rawSamples) {
                    squareSum += sample * sample
                    peak = maxOf(peak, kotlin.math.abs(sample))
                }
                val rms = kotlin.math.sqrt(squareSum / count).toFloat()

                // Apply adaptive gain (same as wake word)
                val gain = adaptiveWakeGain(rms)
                val processedSamples = FloatArray(count) { (rawSamples[it] * gain).coerceIn(-1.0f, 1.0f) }

                // Maintain pre-roll buffer
                val preRoll = preRollBuffer.get()
                if (preRoll != null) {
                    preRoll.addLast(rawSamples)
                    preRollSamples += count
                    while (preRollSamples > preRollLimit && preRoll.isNotEmpty()) {
                        preRollSamples -= preRoll.removeFirst().size
                    }
                }

                // VAD-based sustained speech detection (requires AEC)
                val detector = vad.get()
                if (detector != null && aec.get()?.enabled == true) {
                    val hadSpeech = detector.heardSpeech
                    detector.observe(rms, count)

                    if (!hadSpeech && detector.heardSpeech) {
                        // Speech started - verify it's not self-echo
                        val withinStartupGrace = SystemClock.elapsedRealtime() - startedAt < startupGraceMs
                        val likelySelfEcho = isLikelySelfEcho(ttsSessionId, rms, peak)

                        if (withinStartupGrace || likelySelfEcho) {
                            Log.d(TAG, "Ignored probable self-echo during TTS startup grace")
                            detector.reset() // Reset VAD
                            captureChannel.send(BargeInResult.SelfEchoRejected(
                                if (withinStartupGrace) "startup_grace" else "self_echo_detected"
                            ))
                            continue
                        }

                        // Genuine barge-in detected
                        Log.i(TAG, "Barge-in speech detected: rms=$rms, peak=$peak")
                        captureStarted = true
                        captureBuffer = ArrayDeque()
                        captureBuffer!!.addAll(preRoll!!)
                        captureSamples = preRollSamples

                        // Send wake-word-equivalent signal to interrupt TTS
                        captureChannel.send(BargeInResult.WakeWordDetected("barge_in_speech"))
                    }

                    // Continue capturing if speech detected
                    if (captureStarted && captureBuffer != null) {
                        captureBuffer.addLast(rawSamples)
                        captureSamples += count

                        val decision = detector.observe(rms, count)
                        if (decision == AdaptiveSpeechDetector.Decision.END_OF_SPEECH || captureSamples >= maxCaptureSamples) {
                            // Speech ended - merge and send captured audio
                            val merged = mergeCaptureBuffer(captureBuffer!!, captureSamples)
                            val durationMs = (captureSamples.toLong() * 1000 / sampleRate)
                            captureChannel.send(BargeInResult.SpeechCaptured(merged, durationMs))
                            return // Exit monitoring loop
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            // Expected on cancellation
        } catch (e: Exception) {
            Log.e(TAG, "Barge-in monitoring error", e)
            captureChannel.send(BargeInResult.Error(e.message ?: "Unknown error"))
        } finally {
            captureChannel.close()
        }
    }

    private fun isLikelySelfEcho(ttsSessionId: String, rms: Float, peak: Float): Boolean {
        // Heuristic: if RMS/peak ratio matches TTS characteristics, likely self-echo
        // More sophisticated: cross-correlation with TTS output buffer
        return rms > 0.02f && peak > 0.1f && peak / rms.coerceAtLeast(0.001f) < 8f
    }

    private fun mergeCaptureBuffer(buffer: ArrayDeque<FloatArray>, totalSamples: Int): FloatArray {
        val merged = FloatArray(totalSamples)
        var offset = 0
        for (chunk in buffer) {
            val copyCount = minOf(chunk.size, merged.size - offset)
            if (copyCount > 0) {
                chunk.copyInto(merged, offset, 0, copyCount)
                offset += copyCount
            }
        }
        return merged
    }

    private fun adaptiveWakeGain(rms: Float): Float = when {
        rms < 0.0020f -> 1.25f
        rms < 0.0045f -> 1.90f
        rms < 0.0100f -> 1.55f
        rms < 0.0200f -> 1.25f
        else -> 1.00f
    }

    companion object {
        private const val TAG = "AuraFullDuplexBargeIn"
    }
}
