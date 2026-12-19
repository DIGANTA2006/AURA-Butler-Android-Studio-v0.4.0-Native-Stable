package `in`.diganta.aurabutler.voice

import `in`.diganta.aurabutler.runtime.AuraRuntimeState
import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Segmented Speech Task Manager with Checkpoint/Resume Support.
 *
 * Manages speech as a sequence of segments (sentences/clauses) with:
 * - Exact playback checkpoint tracking per segment
 * - Interruption handling: save checkpoint, process urgent command, resume from checkpoint
 * - No repetition of already-spoken segments on resume (unless explicitly stopped)
 * - LIFO continuation stack for nested interruptions (max depth 6)
 * - Integration with FastSystemSpeaker, Speaker, and PiperSpeaker
 */
class SpeechTaskManager(
    private val fastSpeaker: FastSystemSpeaker,
    private val systemSpeaker: Speaker,
    private val piperSpeaker: PiperSpeaker,
    private val stateMachine: AuraRuntimeStateMachine,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
    private val maxContinuationDepth: Int = 6,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val lock = Any()
    private val currentTask = AtomicReference<SpeechTask?>(null)
    private val continuationStack = ArrayDeque<SpeechContinuation>()
    private val isPaused = AtomicBoolean(false)
    private val isMuted = AtomicBoolean(false)
    private val currentVolume = AtomicReference<Float>(1.0f)
    private val currentRate = AtomicReference<Float>(1.0f)
    private val totalSegmentsSpoken = AtomicInteger(0)
    private val currentSegmentIndex = AtomicInteger(0)

    data class SpeechSegment(
        val text: String,
        val startCharIndex: Int,
        val endCharIndex: Int,
        val segmentIndex: Int
    )

    data class SpeechTask(
        val fullText: String,
        val segments: List<SpeechSegment>,
        val languageTag: String,
        val usePiper: Boolean,
        val onSegmentComplete: (Int, String) -> Unit,
        val onComplete: (Boolean) -> Unit,
        val onError: (Exception) -> Unit
    )

    data class SpeechContinuation(
        val task: SpeechTask,
        val resumeSegmentIndex: Int,
        val interruptedAtCharIndex: Int,
        val interruptedAtElapsedMs: Long
    )

    data class SpeechStatus(
        val isSpeaking: Boolean,
        val isPaused: Boolean,
        val isMuted: Boolean,
        val currentSegment: Int,
        val totalSegments: Int,
        val progressPercent: Float,
        val remainingText: String,
        val volume: Float,
        val rate: Float
    )

    /** Current speech status */
    fun getStatus(): SpeechStatus {
        val task = currentTask.get()
        return if (task != null) {
            val remaining = if (currentSegmentIndex.get() < task.segments.size) {
                task.segments.subList(currentSegmentIndex.get(), task.segments.size)
                    .joinToString(" ") { it.text }
            } else ""
            SpeechStatus(
                isSpeaking = true,
                isPaused = isPaused.get(),
                isMuted = isMuted.get(),
                currentSegment = currentSegmentIndex.get(),
                totalSegments = task.segments.size,
                progressPercent = if (task.segments.isEmpty()) 100f else
                    (currentSegmentIndex.get().toFloat() / task.segments.size * 100).coerceIn(0f, 100f),
                remainingText = remaining,
                volume = currentVolume.get(),
                rate = currentRate.get()
            )
        } else {
            SpeechStatus(
                isSpeaking = false,
                isPaused = false,
                isMuted = isMuted.get(),
                currentSegment = 0,
                totalSegments = 0,
                progressPercent = 100f,
                remainingText = "",
                volume = currentVolume.get(),
                rate = currentRate.get()
            )
        }
    }

    /** Speak text with segmentation and checkpoint support */
    fun speak(
        text: String,
        languageTag: String = "auto",
        usePiper: Boolean = false,
        onSegmentComplete: (Int, String) -> Unit = { _, _ -> },
        onComplete: (Boolean) -> Unit = { _ -> },
        onError: (Exception) -> Unit = { _ -> }
    ) {
        scope.launch {
            try {
                val cleanText = SpeechTextSanitizer.clean(text, languageTag)
                    .take(MAX_SPEECH_CHARS)

                if (cleanText.isBlank()) {
                    onComplete(true)
                    return@launch
                }

                // Segment the text into sentences/clauses
                val segments = SpeechTaskManager.segmentText(cleanText)
                val task = SpeechTask(
                    fullText = cleanText,
                    segments = segments,
                    languageTag = languageTag,
                    usePiper = usePiper,
                    onSegmentComplete = onSegmentComplete,
                    onComplete = onComplete,
                    onError = onError
                )

                currentTask.set(task)
                currentSegmentIndex.set(0)
                totalSegmentsSpoken.set(0)
                isPaused.set(false)

                stateMachine.safeTransition(AuraRuntimeState.SPEAKING, "starting speech task")
                speakSegments(task)
            } catch (e: Exception) {
                onError(e)
                currentTask.set(null)
                stateMachine.safeTransition(AuraRuntimeState.IDLE, "speech task error")
            }
        }
    }

    /** Stop current speech and clear continuations */
    fun stop() {
        scope.launch {
            val task = currentTask.getAndSet(null)
            task?.let { t ->
                t.onComplete(false)
            }
            continuationStack.clear()
            isPaused.set(false)
            fastSpeaker.stop()
            systemSpeaker.stop()
            piperSpeaker.stop()
            stateMachine.safeTransition(AuraRuntimeState.IDLE, "speech stopped by user")
        }
    }

    /** Pause current speech, saving checkpoint */
    fun pause(): Boolean {
        return synchronized(lock) {
            val task = currentTask.get() ?: return@synchronized false
            if (isPaused.get()) return@synchronized false

            val segmentIndex = currentSegmentIndex.get()
            val interruptedAtCharIndex = if (segmentIndex < task.segments.size) {
                task.segments[segmentIndex].startCharIndex
            } else {
                task.fullText.length
            }

            // Save continuation with exact resume point
            val continuation = SpeechContinuation(
                task = task,
                resumeSegmentIndex = segmentIndex,
                interruptedAtCharIndex = interruptedAtCharIndex,
                interruptedAtElapsedMs = clock()
            )

            if (continuationStack.size >= maxContinuationDepth) {
                continuationStack.removeLast()
            }
            continuationStack.addFirst(continuation)

            isPaused.set(true)
            fastSpeaker.stop()
            systemSpeaker.stop()
            piperSpeaker.stop()

            stateMachine.safeTransition(AuraRuntimeState.PAUSED, "speech paused by user")
            Log.i(TAG, "Speech paused at segment $segmentIndex, char $interruptedAtCharIndex")
            true
        }
    }

    /** Resume paused speech from checkpoint */
    fun resume(): Boolean {
        return synchronized(lock) {
            val continuation = continuationStack.pollFirst() ?: return@synchronized false
            isPaused.set(false)

            val task = continuation.task
            val resumeIndex = continuation.resumeSegmentIndex

            currentTask.set(task)
            currentSegmentIndex.set(resumeIndex)
            totalSegmentsSpoken.set(resumeIndex)

            stateMachine.safeTransition(AuraRuntimeState.RESUMING, "resuming speech from checkpoint")
            scope.launch { speakSegmentsFrom(task, resumeIndex) }
            true
        }
    }

    /** Cancel current task and all continuations */
    fun cancelAll() {
        scope.launch {
            currentTask.set(null)
            continuationStack.clear()
            isPaused.set(false)
            fastSpeaker.stop()
            systemSpeaker.stop()
            piperSpeaker.stop()
            stateMachine.safeTransition(AuraRuntimeState.CANCELLED, "all speech cancelled")
        }
    }

    /** Mute assistant voice (distinct from OS volume) */
    fun mute() {
        isMuted.set(true)
        currentVolume.set(0f)
        fastSpeaker.muteAssistant()
    }

    /** Unmute assistant voice */
    fun unmute(): Float {
        isMuted.set(false)
        val volume = 1.0f
        currentVolume.set(volume)
        val prefs = fastSpeaker.unmuteAssistant()
        return prefs.volume
    }

    /** Adjust speech rate (0.5 - 2.0) */
    fun setRate(rate: Float): Float {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        currentRate.set(clamped)
        val prefs = fastSpeaker.speakFaster()
        return prefs.rateMultiplier
    }

    /** Adjust assistant volume (0.0 - 1.0) */
    fun setVolume(volume: Float): Float {
        val clamped = volume.coerceIn(0f, 1f)
        currentVolume.set(clamped)
        return if (volume > 0.5f) {
            fastSpeaker.assistantVolumeUp().volume
        } else {
            fastSpeaker.assistantVolumeDown().volume
        }
    }

    /** Repeat last spoken response */
    fun repeatLast(): Boolean {
        val task = currentTask.get()
        if (task == null) return false

        // Re-speak from beginning
        currentSegmentIndex.set(0)
        totalSegmentsSpoken.set(0)
        scope.launch { speakSegments(task) }
        return true
    }

    /** Speak segments sequentially with checkpoint tracking */
    private suspend fun speakSegments(task: SpeechTask): Unit {
        speakSegmentsFrom(task, 0)
    }

    private suspend fun speakSegmentsFrom(task: SpeechTask, startIndex: Int): Unit {
        // Handle edge case: startIndex already past the end
        if (startIndex >= task.segments.size) {
            currentTask.set(null)
            task.onComplete(true)
            stateMachine.safeTransition(AuraRuntimeState.IDLE, "speech task completed (no segments)")
            return
        }
        
        var index = startIndex
        
        // Loop through segments with explicit exit conditions
        while (index < task.segments.size) {
            // Check if we should continue
            val taskStillCurrent = currentTask.get() == task
            val notPaused = !isPaused.get()
            
            if (!taskStillCurrent || !notPaused) {
                // Interrupted or paused - exit early
                task.onComplete(false)
                return
            }
            
            val segment = task.segments[index]
            currentSegmentIndex.set(index)

            // Speak this segment
            val completed = if (task.usePiper) {
                piperSpeaker.speakAndWait(segment.text)
            } else {
                fastSpeaker.speakAndWait(segment.text, task.languageTag)
            }

            if (!completed || currentTask.get() != task) {
                // Speech failed or task changed
                task.onComplete(false)
                return
            }
            
            totalSegmentsSpoken.incrementAndGet()
            val remainingText = task.segments.subList(index + 1, task.segments.size)
                .joinToString(" ") { it.text }
            task.onSegmentComplete(index, remainingText)
            index++
        }
        
        // All segments completed successfully
        currentTask.set(null)
        task.onComplete(true)
        stateMachine.safeTransition(AuraRuntimeState.IDLE, "speech task completed")
    }

    companion object {
        private const val TAG = "AuraSpeechTaskManager"
        private const val MAX_SPEECH_CHARS = 1_500

        /** Pure segmentation shared by the speech runtime and JVM unit tests. */
        internal fun segmentText(text: String): List<SpeechSegment> {
            val segments = mutableListOf<SpeechSegment>()
            var segmentIndex = 0

            // Split on sentence boundaries (., !, ?) followed by space or end
            val sentenceRegex = Regex("""([.!?।]+)\s+""")
            val matches = sentenceRegex.findAll(text).toList()

            if (matches.isEmpty()) {
                // Single segment
                segments.add(SpeechSegment(text, 0, text.length, 0))
            } else {
                var lastEnd = 0
                for (match in matches) {
                    val endIndex = match.range.last + 1
                    val segmentText = text.substring(lastEnd, endIndex).trim()
                    if (segmentText.isNotBlank()) {
                        segments.add(SpeechSegment(
                            text = segmentText,
                            startCharIndex = lastEnd,
                            endCharIndex = endIndex,
                            segmentIndex = segmentIndex++
                        ))
                    }
                    lastEnd = endIndex
                }

                // Handle trailing text after last punctuation
                if (lastEnd < text.length) {
                    val segmentText = text.substring(lastEnd).trim()
                    if (segmentText.isNotBlank()) {
                        segments.add(SpeechSegment(
                            text = segmentText,
                            startCharIndex = lastEnd,
                            endCharIndex = text.length,
                            segmentIndex = segmentIndex
                        ))
                    }
                }
            }

            // Explicit if-else for Kotlin control flow analysis
            return if (segments.isEmpty()) {
                listOf(SpeechSegment(text, 0, text.length, 0))
            } else {
                segments
            }
        }
    }
}
