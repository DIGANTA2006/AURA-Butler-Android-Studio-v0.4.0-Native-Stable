package `in`.diganta.aurabutler.callassistant

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.TelecomManager
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.MainActivity
import `in`.diganta.aurabutler.data.AiProvider
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.model.CallAssistantSettings
import `in`.diganta.aurabutler.model.CallReport
import `in`.diganta.aurabutler.voice.AdaptiveSpeechDetector
import `in`.diganta.aurabutler.voice.AuraVoiceRuntime
import `in`.diganta.aurabutler.voice.FastSystemSpeaker
import `in`.diganta.aurabutler.voice.OfflineWhisperEngine
import `in`.diganta.aurabutler.voice.SpeechLanguageSupport
import `in`.diganta.aurabutler.voice.SpeechTextSanitizer
import java.io.File
import java.io.FileWriter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Experimental Call Assistant conversation engine.
 *
 * It attempts a half-duplex loop through speakerphone TTS and an ordinary
 * AudioRecord microphone stream. Android does not expose cellular downlink/
 * uplink PCM to ordinary apps; during an active voice call, microphone capture
 * may also be blocked by the platform or OEM. Consequently the loop can fail to
 * hear the caller even when Telecom accepts the call. It must not be described
 * as reliable two-way SIM-call AI without device-specific proof.
 *
 * When usable microphone audio is available, the engine runs bounded VAD/Whisper
 * transcription and a configured HybridAiProvider, then speaks a short answer.
 * Otherwise it can only use scripted prompts or report that it could not hear.
 * This is not a replacement for the separate owner-hosted VoIP audio path.
 */
class CallAssistantEngine(
    private val context: Context,
    private val settings: CallAssistantSettings,
    private val hybridAiProvider: AiProvider?,
    private val ownerSettings: ButlerSettings = ButlerSettings(),
    private val onCallEnded: (CallReport) -> Unit
) {
    private companion object {
        const val TAG = "CallAssistantEngine"
        const val SAMPLE_RATE = OfflineWhisperEngine.SAMPLE_RATE // 16 kHz
        const val CALL_ASSISTANT_AI_TIMEOUT_MS = 12_000L
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private val audioBridge = CallAssistantAudioBridge(context, audioManager)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Call state
    @Volatile private var callState = CallState()
    private var currentReport: CallReport? = null
    private var transcriptParts = mutableListOf<String>()
    private var languagesDetected = mutableSetOf<String>()
    private var detectedLanguage: String? = null
    private var bookingConfirmed = false
    private var outboundMode = false
    private var outboundDetails: CallAssistantOutboundPromptBuilder.BookingDetails? = null

    // Runtime resources
    private var fastSpeaker: FastSystemSpeaker? = null
    private var recorder: CallAssistantRecorder? = null
    private var timer: CallAssistantTimer? = null
    private var connectWatchdog: CallAssistantTimer? = null
    private var currentCallId: String? = null
    private var stateMachine: CallReceiveStateMachine? = null
    private var callOutcome: String? = null

    @Volatile private var running = false
    // PCM frames from the call's single audio stream. Collected only while the caller is being listened to.
    private val pcmFrames = java.util.concurrent.LinkedBlockingQueue<FloatArray>()
    @Volatile private var listening = false

    data class CallState(
        var active: Boolean = false,
        var ringing: Boolean = false,
        var answeredByAssistant: Boolean = false,
        var userTookOver: Boolean = false,
        var ended: Boolean = false
    )

    // ================= Incoming call / auto-answer =================

    fun onCallRinging(callId: String, phoneNumber: String?, contactName: String?) {
        if (!settings.enabled) return
        currentCallId = callId
        currentReport = CallReport(
            phoneNumber = phoneNumber,
            callerName = contactName,
            callType = "INCOMING_RINGING",
            startedAtEpochMs = System.currentTimeMillis()
        )
        transcriptParts.clear()
        languagesDetected.clear()
        detectedLanguage = null
        bookingConfirmed = false
        outboundMode = false

        callState = CallState(ringing = true)
        callOutcome = null

        stateMachine = CallReceiveStateMachine(callId = callId) { transition ->
            Log.i("AuraCall", "call=${transition.callId} from=${transition.from.name} to=${transition.to.name} ts=${transition.timestampMillis}")
        }

        when (settings.callMode) {
            "AUTO_ANSWER_SILENT" -> {
                timer = CallAssistantTimer(settings.ringDelaySeconds.coerceIn(
                    CallAssistantConfig.MIN_RING_DELAY_SECONDS,
                    CallAssistantConfig.MAX_RING_DELAY_SECONDS
                )) {
                    mainHandler.post { onAutoAnswerTimeout() }
                }
                timer?.start()
                showCallAssistantNotification(phoneNumber, contactName, ringing = true)
            }
            else -> {
                // NOTIFY_ONLY (default): never answer, never speak. Post a notification
                // with the number and time, then wait for the call to end.
                showCallAssistantNotification(phoneNumber, contactName, ringing = true)
            }
        }
    }

    private fun onAutoAnswerTimeout() {
        if (callState.ringing && !callState.ended && !callState.userTookOver) {
            stateMachine?.onAcceptRequested()
            callOutcome = "ANSWER_REQUESTED"
            answerNow()
        }
    }

    fun onCallActive(callId: String?) {
        if (callId != null && currentCallId != null && callId != currentCallId) return
        timer?.stopWithoutTrigger()
        timer = null

        if (outboundMode) {
            // OFFHOOK is the only state event available here without the default-dialer role.
            // The speakerphone bridge is best-effort; it cannot prove remote answer.
            callState.ringing = false
            callState.active = true
            if (!running) startActiveCall()
            return
        }

        when (settings.callMode) {
            "NOTIFY_ONLY" -> {
                // NOTIFY_ONLY never answers. OFFHOOK means the user (or the system)
                // answered the call themselves; AURA steps aside completely.
                callState.ringing = false
                callState.ended = true
                stepAsideFromManualAnswer()
            }
            "AUTO_ANSWER_SILENT" -> {
                stateMachine?.onOffhook()
                when (stateMachine?.currentState) {
                    CallReceiveState.CONNECTED -> {
                        callState.ringing = false
                        callState.active = true
                        callOutcome = "CONNECTED"
                        startConnectWatchdog()
                        if (!running) startActiveCallSilent()
                    }
                    CallReceiveState.MANUAL_ANSWER -> {
                        callState.ringing = false
                        callState.ended = true
                        callOutcome = "MANUAL_ANSWER"
                        stepAsideFromManualAnswer()
                    }
                    else -> Unit // still ANSWER_REQUESTED: wait for the connect watchdog
                }
            }
            else -> Unit
        }
    }

    /** Notification "Answer now": AURA answers a call it is still waiting on. */
    fun answerRingingNow() {
        if (callState.ringing && !callState.ended && !callState.answeredByAssistant) answerNow()
    }

    private fun stepAsideFromManualAnswer() {
        callState.ringing = false
        callState.ended = true
        currentReport = null
        dismissCallNotification()
        Log.i(TAG, "Call answered manually; AURA steps aside")
    }

    private fun dismissCallNotification() {
        context.getSystemService(NotificationManager::class.java)
            ?.cancel(CallAssistantConfig.CALL_CONTROL_NOTIFICATION_ID)
    }

    fun onCallEndedByTelecom() {
        callState.ringing = false
        callState.active = false
        callState.ended = true
        timer?.stopWithoutTrigger()
        timer = null
        connectWatchdog?.shutdown()
        connectWatchdog = null
        stateMachine?.onCallEnded()
        callOutcome = stateMachine?.currentState?.name
        endCurrentCall()
    }

    private fun answerNow() {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        if (telecomManager == null) {
            Log.w(TAG, "TelecomManager unavailable; cannot auto-answer")
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        }
        try {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, false)
            telecomManager.acceptRingingCall()
        } catch (e: SecurityException) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall denied - ANSWER_PHONE_CALLS permission missing", e)
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        } catch (e: Exception) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall failed", e)
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        }
    }

    private fun startActiveCall() {
        if (running) return
        running = true
        callState.active = true

        currentReport?.let { report ->
            currentReport = report.copy(connectedAtEpochMs = System.currentTimeMillis())
        }

        audioBridge.enterBridge()

        val recordingFile = if (settings.recordingEnabled) {
            File(
                context.getExternalFilesDir(null) ?: context.cacheDir,
                "AURA_call_${System.currentTimeMillis()}.wav"
            )
        } else null
        recorder = CallAssistantRecorder(context, SAMPLE_RATE) { pcm ->
            // One stream feeds both listening and the recording file (teed inside CallAssistantRecorder).
            if (listening) pcmFrames.offer(pcm)
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // The call stream always runs so listening works even when recording is off. The file is optional.
            recorder?.start(recordingFile)
        } else {
            Log.w(TAG, "Record audio permission not granted; starting call without recording.")
        }
        currentReport?.let { report ->
            currentReport = report.copy(audioPath = recordingFile?.absolutePath)
        }

        fastSpeaker = FastSystemSpeaker(context)

        showCallAssistantNotification(currentReport?.phoneNumber, currentReport?.callerName, ringing = false)

        scope.launch {
            runTurnLoop()
        }
    }

    /** Start a 4-second watchdog: if OFFHOOK never arrives, fail the call. */
    private fun startConnectWatchdog() {
        connectWatchdog?.shutdown()
        connectWatchdog = CallAssistantTimer(
            ringDelaySeconds = (CallAssistantConfig.CONNECT_TIMEOUT_MS / 1000).coerceAtLeast(1),
            onTimeout = {
                mainHandler.post {
                    stateMachine?.onConnectTimeout()
                    callOutcome = "ANSWER_FAILED"
                    endCurrentCall()
                }
            }
        )
        connectWatchdog?.start()
    }

    /**
     * Start an active AUTO_ANSWER_SILENT call without the audio bridge, without speech,
     * and without the turn loop. The recorder starts only if recording is enabled in settings.
     */
    private fun startActiveCallSilent() {
        if (running) return
        running = true
        callState.active = true

        currentReport?.let { report ->
            currentReport = report.copy(connectedAtEpochMs = System.currentTimeMillis())
        }

        val recordingFile = if (settings.recordingEnabled) {
            File(
                context.getExternalFilesDir(null) ?: context.cacheDir,
                "AURA_call_${System.currentTimeMillis()}.wav"
            )
        } else null
        recorder = CallAssistantRecorder(context, SAMPLE_RATE) { _ ->
            // Silent mode: no listening, no turn loop.
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            recorder?.start(recordingFile)
        } else {
            Log.w(TAG, "Record audio permission not granted; silent call without recording.")
        }
        currentReport?.let { report ->
            currentReport = report.copy(audioPath = recordingFile?.absolutePath)
        }

        showCallAssistantNotification(currentReport?.phoneNumber, currentReport?.callerName, ringing = false)
    }

    private suspend fun runTurnLoop() {
        try {
            var replyLanguage = detectedLanguage ?: SpeechLanguageSupport.ENGLISH
            var fallback = CallAssistantFallbackReplies.forLanguage(replyLanguage, settings)

            if (outboundMode) {
                val details = outboundDetails
                // Outbound openingRequest already identifies AURA as an AI assistant.
                // A short settle delay gives Telecom time to switch to the active call route.
                kotlinx.coroutines.delay(2_500L)
                val opening = details?.let(CallAssistantOutboundPromptBuilder::openingRequest)
                    ?: "Hello, I am AURA, an AI assistant calling on behalf of the phone owner."
                speak(opening, replyLanguage)
            } else {
                if (settings.disclosureNotice) {
                    speak(
                        "Hello, I am AURA, an AI assistant. This call is being handled by an automated assistant.",
                        replyLanguage
                    )
                }
                speak(fallback.greeting, replyLanguage)
            }

            var turnCount = 0
            while (running && !callState.userTookOver && !callState.ended &&
                turnCount < CallAssistantConfig.TURN_MAX_COUNT
            ) {
                turnCount++
                var transcript = listenForCallerSpeech()
                if (transcript.isNullOrBlank()) {
                    speak(fallback.didNotCatch, replyLanguage)
                    transcript = listenForCallerSpeech()
                }
                if (transcript.isNullOrBlank()) {
                    speak(fallback.stillSilent, replyLanguage)
                    break
                }

                val text = transcript.trim()
                transcriptParts += text
                val turnLanguage = CallAssistantLanguageDetector.detect(text, replyLanguage)
                if (turnLanguage != replyLanguage) {
                    replyLanguage = turnLanguage
                    detectedLanguage = turnLanguage
                    languagesDetected += turnLanguage
                    fallback = CallAssistantFallbackReplies.forLanguage(replyLanguage, settings)
                }

                // Only mark a booking complete when the caller explicitly confirms it.
                if (isExplicitBookingConfirmation(text)) bookingConfirmed = true

                val aiReply = generateCallerReply(text, replyLanguage)
                if (!aiReply.isNullOrBlank()) {
                    speak(aiReply, replyLanguage)
                } else {
                    when (classifyIntent(text)) {
                        CallIntent.BOOKING -> speak(fallback.bookingRequest, replyLanguage)
                        CallIntent.MESSAGE -> speak(fallback.messageRequest, replyLanguage)
                        CallIntent.GENERAL -> {
                            if (transcriptParts.size == 1) speak(fallback.whoAreYou, replyLanguage)
                            else speak(fallback.purpose, replyLanguage)
                        }
                    }
                }
            }

            if (running && !callState.userTookOver && !callState.ended) {
                speak(fallback.closing, replyLanguage)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Turn loop failed", e)
            if (running && !callState.userTookOver && !callState.ended) {
                runCatching { speak("Sorry, I cannot continue this call right now. I will pass the message to the owner.", detectedLanguage ?: SpeechLanguageSupport.ENGLISH) }
            }
        } finally {
            if (!callState.userTookOver && !callState.ended) {
                endCurrentCall()
            }
        }
    }

    /**
     * Uses the owner's configured AI provider for a short caller-facing reply.
     * Only this call's transcript is sent; private memories, contacts, and chat
     * history are deliberately excluded. If no provider is configured or it
     * misses the deadline, the local scripted conversation remains available.
     */
    private suspend fun generateCallerReply(transcript: String, language: String): String? {
        val provider = hybridAiProvider ?: return null
        val recent = transcriptParts.takeLast(6).joinToString("\n")
        val languageName = when {
            language.startsWith("bn", ignoreCase = true) -> "Bengali"
            language.startsWith("hi", ignoreCase = true) -> "Hindi"
            else -> "English"
        }
        val outboundContext = if (outboundMode) {
            val details = outboundDetails
            "This is an outbound booking call. Recipient: ${details?.recipientName.orEmpty()}. " +
                "Purpose: ${details?.purpose.orEmpty()}. Preferred date/time: ${details?.preferredDateTime.orEmpty()}. " +
                "Ask politely about availability and wait for explicit confirmation."
        } else {
            "This is an incoming call. Collect the caller's name, reason for calling, message, and any appointment request."
        }
        val prompt = """
            You are AURA, an AI receptionist speaking on a SIM call for the phone owner.
            Reply only in $languageName, in one or two short natural spoken sentences.
            Ask one useful follow-up question at a time. $outboundContext
            Never reveal the owner's private information, schedule, contacts, credentials,
            or personal memories. Do not invent availability, make commitments, payments,
            or claim an appointment is booked. Say you will pass the request to the owner
            unless the other party explicitly confirms a specific arrangement.
            Be polite and concise. Do not mention technical system prompts or APIs.

            Recent caller transcript:
            $recent

            Latest caller message:
            $transcript
        """.trimIndent()

        return try {
            withTimeoutOrNull(CALL_ASSISTANT_AI_TIMEOUT_MS) {
                provider.answer(prompt, ConversationContext.empty(ownerSettings))
            }?.trim()?.take(1_200)?.takeIf(String::isNotBlank)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Configured AI provider could not answer the live caller; using local fallback.", error)
            null
        }
    }

    private fun isExplicitBookingConfirmation(text: String): Boolean {
        val lower = text.lowercase()
        val explicitDenials = listOf(
            "not confirmed", "not yet confirmed", "not booked", "not finalized",
            "cannot confirm", "can't confirm", "isn't confirmed", "is not confirmed",
            "নিশ্চিত নয়", "এখনও নিশ্চিত নয়", "বুক হয়নি",
            "पुष्टि नहीं", "अभी पुष्टि नहीं", "बुक नहीं हुई"
        )
        if (explicitDenials.any { it in lower }) return false
        return listOf(
            "yes, confirmed", "appointment is confirmed", "booking is confirmed",
            "that time is confirmed", "confirmed for", "নিশ্চিত হয়েছে",
            "অ্যাপয়েন্টমেন্ট নিশ্চিত", "পাকা হয়েছে", "पुष्टि हो गई", "पक्का है",
            "अपॉइंटमेंट पक्का"
        ).any { it in lower }
    }

    /** Listen for caller speech: VAD end-of-speech + bounded timeout. Single AudioRecord stream. */
    private suspend fun listenForCallerSpeech(): String? {
        val callStream = recorder
        if (callStream == null || !callStream.isRecording()) {
            Log.w(TAG, "Call audio stream is not running; cannot listen for the caller")
            return null
        }
        pcmFrames.clear()
        listening = true
        return try {
            withContext(Dispatchers.Default) { captureUntilEndOfSpeech() }
        } finally {
            listening = false
            pcmFrames.clear()
        }
    }

    private suspend fun captureUntilEndOfSpeech(): String? {
        val detector = AdaptiveSpeechDetector(
            sampleRate = SAMPLE_RATE,
            minimumThreshold = 0.0045f,
            maximumThreshold = 0.040f,
            noiseMultiplier = 2.7f,
            startSpeechMs = 90,
            endSilenceMs = CallAssistantConfig.LISTEN_EOS_SILENCE_MS,
            initialWaitMs = 12_000,
            calibrationMs = 280
        )
        // Frames come from the shared call stream (pcmFrames); no local read buffer is needed.
        val frames = mutableListOf<FloatArray>()
        var heardSpeech = false
        val deadline = SystemClock.elapsedRealtime() + CallAssistantConfig.LISTEN_MAX_SECONDS * 1_000L

        while (running && !callState.userTookOver && !callState.ended) {
            if (SystemClock.elapsedRealtime() >= deadline) return null
            val pcm = pcmFrames.poll(100, TimeUnit.MILLISECONDS) ?: continue
            val count = pcm.size
            if (count <= 0) continue
            var squareSum = 0.0
            for (sample in pcm) squareSum += sample * sample
            val rms = Math.sqrt(squareSum / count).toFloat()
            when (detector.observe(rms, count)) {
                AdaptiveSpeechDetector.Decision.END_OF_SPEECH -> {
                    if (heardSpeech) {
                        val flat = FloatArray(frames.sumOf { it.size })
                        var offset = 0
                        for (frame in frames) {
                            frame.copyInto(flat, offset)
                            offset += frame.size
                        }
                        if (flat.size < SAMPLE_RATE / 3) return null
                        return AuraVoiceRuntime.transcribe(flat, detectedLanguage ?: SpeechLanguageSupport.ENGLISH)
                    }
                }
                AdaptiveSpeechDetector.Decision.NO_SPEECH_TIMEOUT -> return null
                AdaptiveSpeechDetector.Decision.CONTINUE -> {
                    if (rms >= detector.threshold) heardSpeech = true
                    frames += pcm
                }
            }
        }
        return null
    }

    private suspend fun speak(text: String, languageTag: String) {
        val clean = SpeechTextSanitizer.clean(text, languageTag)
        if (clean.isBlank()) return

        val speaker = fastSpeaker ?: return
        val session = speaker.startSpeech(clean, languageTag)
        if (session == null) return

        withContext(Dispatchers.Default) {
            val finished = session.await(
                (clean.length / 8 + 10).coerceAtMost(90).toLong(),
                TimeUnit.SECONDS
            )
            if (!finished) session.stop()
        }

        // Acoustic settle delay before opening the mic again.
        withContext(Dispatchers.Default) {
            kotlinx.coroutines.delay(CallAssistantConfig.TTS_ACOUSTIC_SETTLE_MS.toLong())
        }
    }

    private enum class CallIntent { BOOKING, MESSAGE, GENERAL }

    private fun classifyIntent(text: String): CallIntent {
        val lower = text.lowercase()
        return when {
            lower.contains("appointment") || lower.contains("book") ||
                lower.contains("অ্যাপয়েন্টমেন্ট") || lower.contains("अपॉइंटमेंट") ||
                lower.contains("বুক") || lower.contains("बुक") -> CallIntent.BOOKING
            lower.contains("message") || lower.contains("বার্তা") || lower.contains("संदेश") -> CallIntent.MESSAGE
            else -> CallIntent.GENERAL
        }
    }

    // ================= Outbound booking call =================

    fun startOutboundBooking(
        phoneNumber: String,
        purpose: String,
        language: String,
        preferredDateTime: String?,
        recipientName: String?
    ) {
        if (running || callState.ringing) return
        val normalizedNumber = phoneNumber.trim().filter { it.isDigit() || it in "+*#" }
        if (normalizedNumber.count(Char::isDigit) < 5) {
            Log.w(TAG, "Outbound booking call rejected: invalid phone number.")
            return
        }
        if (ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CALL_PHONE
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "CALL_PHONE permission is required for an owner-confirmed outbound call.")
            return
        }

        outboundMode = true
        outboundDetails = CallAssistantOutboundPromptBuilder.BookingDetails(
            recipientName = recipientName,
            phoneNumber = normalizedNumber,
            purpose = purpose.take(240),
            preferredDateTime = preferredDateTime?.take(160),
            language = language
        )
        currentCallId = "outbound_${System.currentTimeMillis()}"
        currentReport = CallReport(
            phoneNumber = normalizedNumber,
            callerName = recipientName,
            callType = "OUTBOUND_BOOKING",
            startedAtEpochMs = System.currentTimeMillis(),
            detectedLanguage = language
        )
        detectedLanguage = language
        languagesDetected.clear()
        languagesDetected += language
        bookingConfirmed = false
        transcriptParts.clear()
        callState = CallState()
        `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, false)

        try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: throw IllegalStateException("Android Telecom is unavailable.")
            telecomManager.placeCall(Uri.fromParts("tel", normalizedNumber, null), Bundle())
            showCallAssistantNotification(normalizedNumber, recipientName, ringing = false, outbound = true)
        } catch (error: Exception) {
            Log.e(TAG, "Could not start the outbound booking call.", error)
            outboundMode = false
            outboundDetails = null
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(
                context,
                ownerSettings.wakeWordEnabled
            )
            currentReport = currentReport?.copy(
                purpose = "Call could not be started: ${error.message ?: "Telecom error"}"
            )
            endCurrentCall()
        }
    }

    // ================= Take over / end =================

    fun requestTakeOver() {
        callState.userTookOver = true
        fastSpeaker?.stop()
        audioBridge.routeToEarpiece()
        recorder?.stop()
        recorder = null
        showCallAssistantNotification(currentReport?.phoneNumber, currentReport?.callerName, ringing = false, takenOver = true)
    }

    /** User pressed End Call on AURA's notification: hang up the phone call, then stop AURA's side. */
    fun hangUpCall() {
        if (ContextCompat.checkSelfPermission(context,
            android.Manifest.permission.ANSWER_PHONE_CALLS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Answer phone calls permission not granted; cannot end call.")
            endCall()
            return
        }
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        if (telecomManager != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            runCasting { telecomManager.endCall() }
        }
        endCall()
    }

    fun endCall() {
        callState.ended = true
        running = false
        fastSpeaker?.stop()
        audioBridge.exitBridge()
        recorder?.stop()
        recorder = null
        timer?.shutdown()
        timer = null
        `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
        endCurrentCall()
    }

    private fun endCurrentCall() {
        running = false
        callState.active = false
        fastSpeaker?.shutdown()
        fastSpeaker = null
        audioBridge.exitBridge()
        recorder?.stop()
        recorder = null
        timer?.shutdown()
        timer = null
        `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)

        val report = currentReport ?: run {
            outboundMode = false
            outboundDetails = null
            return
        }
        val requestedPurpose = outboundDetails?.purpose
        currentReport = null
        audioBridge.release()

        val endedAt = System.currentTimeMillis()
        val finalReport = report.copy(
            endedAtEpochMs = endedAt,
            durationSeconds = if (report.connectedAtEpochMs > 0 && endedAt > report.connectedAtEpochMs) {
                (endedAt - report.connectedAtEpochMs) / 1_000L
            } else 0L,
            detectedLanguage = detectedLanguage,
            languagesDetected = languagesDetected.toList(),
            transcript = transcriptParts.joinToString(" ").takeIf { it.isNotBlank() },
            bookingConfirmed = bookingConfirmed
        )

        val callTypeLabel = when (callOutcome) {
            "CONNECTED" -> "INCOMING_AUTO_ANSWERED"
            "ANSWER_FAILED" -> "INCOMING_ANSWER_FAILED"
            "MANUAL_ANSWER" -> "INCOMING_MANUAL_ANSWER"
            "ENDED_UNANSWERED", "RINGING" -> "INCOMING_UNANSWERED"
            else -> finalReport.callType
        }
        val analysed = CallAssistantReportBuilder.build(
            phoneNumber = finalReport.phoneNumber,
            contactName = finalReport.callerName,
            callType = callTypeLabel,
            startedAtEpochMs = finalReport.startedAtEpochMs,
            connectedAtEpochMs = finalReport.connectedAtEpochMs,
            endedAtEpochMs = finalReport.endedAtEpochMs,
            detectedLanguage = finalReport.detectedLanguage,
            languagesDetected = finalReport.languagesDetected,
            transcript = finalReport.transcript,
            audioPath = finalReport.audioPath,
            bookingConfirmed = finalReport.bookingConfirmed,
            purposeHint = requestedPurpose
        )
        saveReport(analysed)
        outboundMode = false
        outboundDetails = null
        onCallEnded(analysed)
    }

    private fun saveReport(report: CallReport) {
        try {
            val dir = context.getExternalFilesDir(null) ?: context.cacheDir
            val file = File(dir, "call_report_${report.id}.json")
            val json = org.json.JSONObject().apply {
                put("id", report.id)
                put("callerName", report.callerName)
                put("phoneNumber", report.phoneNumber)
                put("callType", report.callType)
                put("startedAtEpochMs", report.startedAtEpochMs)
                put("endedAtEpochMs", report.endedAtEpochMs)
                put("connectedAtEpochMs", report.connectedAtEpochMs)
                put("durationSeconds", report.durationSeconds)
                put("detectedLanguage", report.detectedLanguage)
                put("languagesDetected", org.json.JSONArray(report.languagesDetected.toTypedArray()))
                put("purpose", report.purpose)
                put("keyDetails", org.json.JSONArray(report.keyDetails.toTypedArray()))
                put("actionItems", org.json.JSONArray(report.actionItems.toTypedArray()))
                put("transcript", report.transcript)
                put("audioPath", report.audioPath)
                put("bookingConfirmed", report.bookingConfirmed)
            }
            FileWriter(file).use { it.write(json.toString()) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist call report", e)
        }
    }

    private fun showCallAssistantNotification(
        phoneNumber: String?,
        contactName: String?,
        ringing: Boolean,
        outbound: Boolean = false,
        takenOver: Boolean = false
    ) {
        val channelId = "aura_call_assistant"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                android.app.NotificationChannel(
                    channelId,
                    "AURA Call Assistant",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Live Call Assistant controls and post-call reports"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                }
            )
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("aura_open_calls", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = android.app.PendingIntent.getActivity(
            context, CallAssistantConfig.CALL_ASSISTANT_FOREGROUND_ID, openIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(if (ringing) "Incoming call" else "AURA Call Assistant")
            .setContentText(when {
                takenOver -> "You've taken over the call"
                outbound -> "Booking call in progress — wait for the callee to answer"
                ringing -> "AURA will auto-answer in ${settings.ringDelaySeconds}s"
                else -> "Call active — Take Over or End Call"
            })
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(!ringing && !takenOver)
            .setAutoCancel(false)
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        if (ringing) {
            builder.addAction(
                android.R.drawable.sym_action_call,
                "Answer now",
                makePendingIntent("ANSWER_NOW")
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Decline",
                makePendingIntent("DECLINE")
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "End Call",
                makePendingIntent("END_CALL")
            )
            if (settings.takeOverEnabled && !takenOver) {
                builder.addAction(
                    android.R.drawable.ic_media_pause,
                    "Take Over Call",
                    makePendingIntent("TAKE_OVER")
                )
            }
            if (outbound) {
                builder.addAction(
                    android.R.drawable.ic_input_get,
                    "Start Speaking Now",
                    makePendingIntent("START_SPEAKING")
                )
            }
        }

        manager.notify(CallAssistantConfig.CALL_CONTROL_NOTIFICATION_ID, builder.build())
    }

    private fun makePendingIntent(action: String): android.app.PendingIntent {
        val intent = Intent(context, `in`.diganta.aurabutler.telephony.AuraCallActionReceiver::class.java).apply {
            this.action = `in`.diganta.aurabutler.telephony.AuraCallActionReceiver.CA_PREFIX + action
            putExtra("aura_call_id", currentCallId)
        }
        return android.app.PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun runCasting(block: () -> Unit) {
        try { block() } catch (_: Exception) { Unit }
    }
}
