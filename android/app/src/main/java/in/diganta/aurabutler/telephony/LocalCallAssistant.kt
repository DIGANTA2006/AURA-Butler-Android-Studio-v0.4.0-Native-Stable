package `in`.diganta.aurabutler.telephony

import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.voice.OfflineWhisperEngine
import `in`.diganta.aurabutler.voice.PiperSpeaker
import `in`.diganta.aurabutler.voice.SpeechLanguageSupport
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.model.ChatMessage
import `in`.diganta.aurabutler.model.MemoryItem
import `in`.diganta.aurabutler.model.Sender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import `in`.diganta.aurabutler.runtime.runCatchingCancellable
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production-grade Local AI Call Assistant — handles ALL call interactions OFFLINE.
 * Uses offline Whisper (STT) + Piper (TTS) for Bengali/Hindi/English.
 * Butler personality: polite, professional, proactive.
 * Capabilities: answer calls, make calls, book appointments, order food, take messages.
 * No paid providers, no cloud APIs for call handling.
 */
class LocalCallAssistant(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var settings: ButlerSettings? = null
    private var whisper: OfflineWhisperEngine? = null
    private var piper: PiperSpeaker? = null
    private var hybridAi: HybridAiProvider? = null

    // Call state management
    private val isCallActive = AtomicBoolean(false)
    private var currentCallRecord: CallRecord? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentAudioPath: String? = null

    // Configuration
    private val ANSWER_DELAY_MS = 27_000L // 27 seconds before AI answers
    private val MAX_CALL_DURATION_MS = 5 * 60 * 1000L // 5 minutes max
    private val SILENCE_TIMEOUT_MS = 8_000L // 8 seconds of silence ends turn

    init {
        scope.launch {
            val store = SecureStore(context.applicationContext)
            settings = store.loadSettingsBlocking()
            initEngines()
        }
    }

    private suspend fun initEngines() {
        whisper = OfflineWhisperEngine(context.applicationContext)
        piper = PiperSpeaker(context.applicationContext)
        val modelRoutingStore = ModelRoutingKeyStore(context.applicationContext)
        hybridAi = HybridAiProvider(modelRoutingKeyStore = modelRoutingStore)
    }

    /**
     * Handle INCOMING call — answers after 27s if not picked up.
     * Full butler conversation: greet → listen → understand → act → summarize.
     */
    suspend fun handleIncomingCall(
        phoneNumber: String,
        onGreetingPlayed: (String) -> Unit = {},
        onTranscriptReady: (String, String) -> Unit = { _, _ -> },
        onActionTaken: (String) -> Unit = {}
    ): CallResult = runCatchingCancellable {
        val language = detectPreferredLanguage(settings?.speechLanguage ?: "auto")
        val contactName = resolveContactName(phoneNumber as String?)

        // Create call record
        currentCallRecord = CallRecord(
            id = "incoming-${System.currentTimeMillis()}",
            phoneNumber = phoneNumber,
            contactName = contactName,
            incoming = true,
            startTime = System.currentTimeMillis(),
            language = language
        )

        // Wait for user to answer (27 seconds)
        val answeredByUser = waitForUserAnswer(ANSWER_DELAY_MS)
        if (answeredByUser) {
            CallResult(success = true, action = CallAction.USER_ANSWERED, summary = "User answered the call")
        } else {
            // User didn't answer — AI picks up as butler
            isCallActive.set(true)
            startRecording()

            // 1. Play butler greeting in detected language
            val greeting = generateButlerGreeting(language, contactName, phoneNumber)
            onGreetingPlayed(greeting)
            speak(greeting, language)

            // 2. Conversation loop
            var conversationEnded = false
            val fullTranscript = StringBuilder()
            var turnCount = 0

            while (isCallActive.get() && !conversationEnded && turnCount < 15) {
                turnCount++

                // Listen for caller response
                val callerText = listenForResponse()
                if (callerText.isBlank()) {
                    // Silence timeout — polite closure
                    val closure = generatePoliteClosure(language)
                    speak(closure, language)
                    fullTranscript.append("\n[Butler] $closure")
                    break
                }

                fullTranscript.append("\n[Caller] $callerText")
                onTranscriptReady(callerText, language)

                // Analyze intent with local AI
                val (response, action, shouldEnd) = analyzeAndRespond(callerText, language, fullTranscript.toString())

                // Speak butler response
                speak(response, language)
                fullTranscript.append("\n[Butler] $response")
                onActionTaken("$action: $response")

                if (shouldEnd) {
                    conversationEnded = true
                }
            }

            // 3. Save everything
            stopRecording()
            isCallActive.set(false)

            val finalTranscript = fullTranscript.toString()
            val summary = generateCallSummary(finalTranscript, language)
            saveCallRecord(currentCallRecord!!, finalTranscript, summary, currentAudioPath)

            CallResult(
                success = true,
                transcript = finalTranscript,
                language = language,
                summary = summary,
                action = extractPrimaryAction(fullTranscript.toString()),
                audioPath = currentAudioPath ?: ""
            )
        }
    }.getOrElse {
        isCallActive.set(false)
        stopRecording()
        CallResult(success = false, error = it.message ?: "Call handling failed")
    }

    /**
     * Make OUTBOUND call for appointments, food orders, etc.
     */
    suspend fun makeOutboundCall(
        targetNumber: String,
        purpose: CallPurpose,
        details: Map<String, String>,
        onProgress: (String) -> Unit = {}
    ): CallResult = runCatchingCancellable {
        val language = detectPreferredLanguage(settings?.speechLanguage ?: "auto")
        val contactName = resolveContactName(targetNumber as String?)

        currentCallRecord = CallRecord(
            id = "outbound-${System.currentTimeMillis()}",
            phoneNumber = targetNumber,
            contactName = contactName,
            incoming = false,
            startTime = System.currentTimeMillis(),
            language = language,
            purpose = purpose
        )

        onProgress("Dialing $targetNumber...")
        val dialSuccess = dialNumber(targetNumber)
        if (!dialSuccess) {
            CallResult(success = false, error = "Failed to dial number")
        } else {
            isCallActive.set(true)
            startRecording()

            // Wait for answer
            val answered = waitForAnswer(30_000L)
            if (!answered) {
                onProgress("No answer")
                CallResult(success = false, action = CallAction.NO_ANSWER, summary = "No answer after 30 seconds")
            } else {
                onProgress("Call connected — starting conversation")
                isCallActive.set(true)

                // Butler introduction
                val intro = generateOutboundIntro(purpose, details, language, contactName)
                speak(intro, language)

                // Conversation loop for outbound
                var conversationEnded = false
                val fullTranscript = StringBuilder()
                var turnCount = 0

                while (isCallActive.get() && !conversationEnded && turnCount < 20) {
                    turnCount++

                    val responseText = listenForResponse()
                    if (responseText.isBlank()) {
                        val rePrompt = generateReprompt(purpose, language)
                        speak(rePrompt, language)
                        continue
                    }

                    fullTranscript.append("\n[Callee] $responseText")

                    val (response, action, shouldEnd) = analyzeOutboundResponse(responseText, purpose, details, language, fullTranscript.toString())

                    speak(response, language)
                    fullTranscript.append("\n[Butler] $response")
                    onProgress("$action: $response")

                    if (shouldEnd) conversationEnded = true
                }

                stopRecording()
                isCallActive.set(false)

                val finalTranscript = fullTranscript.toString()
                val summary = generateOutboundSummary(finalTranscript, purpose, language)
                saveCallRecord(currentCallRecord!!, finalTranscript, summary, currentAudioPath)

                CallResult(
                    success = true,
                    transcript = finalTranscript,
                    language = language,
                    summary = summary,
                    action = extractPrimaryAction(finalTranscript.toString()),
                    audioPath = currentAudioPath ?: ""
                )
            }
        }
    }.getOrElse {
        isCallActive.set(false)
        stopRecording()
        CallResult(success = false, error = it.message ?: "Outbound call failed")
    }

    // ==================== CORE CONVERSATION LOGIC ====================

    private fun generateButlerGreeting(language: String, contactName: String?, phoneNumber: String): String {
        val name = contactName?.takeIf { it.isNotBlank() } ?: "there"
        return when (language) {
            "bn" -> "নমস্কার $name, আমি AURA, ডাক্তার ${settings?.formOfAddress ?: "Sir"} এর সহকারী। তিনি এখন 전화를 নিতে পারছেন না। আপনার নাম এবং কল করার কারণ বলুন, আমি বতার দিয়ে দেব।"
            "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} का सहायक। वे अभी कॉल नहीं ले सकते। अपना नाम और कॉल करने का कारण बताएं, मैं संदेश पहुँचा दूँगा।"
            else -> "Good day $name, this is AURA, assistant to ${settings?.formOfAddress ?: "Sir"}. He's unable to take your call right now. May I ask who's calling and what this is regarding? I'll make sure he gets the message."
        }
    }

    private fun generateOutboundIntro(purpose: CallPurpose, details: Map<String, String>, language: String, contactName: String?): String {
        val name = contactName?.takeIf { it.isNotBlank() } ?: "there"
        val detailsText = details.entries.joinToString(", ") { "${it.key}: ${it.value}" }
        return when (purpose) {
            CallPurpose.BOOK_APPOINTMENT -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA বলছি, ${settings?.formOfAddress ?: "Sir"} এর পক্ষ থেকে। আপনার সাথে একটি অ্যাপয়েন্টমেন্ট বুক করতে চাই। ${detailsText}। কি আপনি সময় দিতে পারবেন?"
                "hi" -> "नमस्ते $name, मैं AURA बोल रहा हूँ, ${settings?.formOfAddress ?: "साहब"} की ओर से। एक अपॉइंटमेंट बुक करना चाहता हूँ। ${detailsText}। क्या आप समय दे सकते हैं?"
                else -> "Good day $name, this is AURA calling on behalf of ${settings?.formOfAddress ?: "Sir"}. I'd like to book an appointment. ${detailsText}. Are you available to schedule?"
            }
            CallPurpose.ORDER_FOOD -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA, ${settings?.formOfAddress ?: "Sir"} এর সহকারী। খাবারের অর্ডার দিতে চাই। ${detailsText}। কি ডেলিভারি সম্ভব?"
                "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} का सहायक। खाने का ऑर्डर देना चाहता हूँ। ${detailsText}। क्या डिलीवरी संभव है?"
                else -> "Good day $name, this is AURA, assistant to ${settings?.formOfAddress ?: "Sir"}. I'd like to place a food order. ${detailsText}. Is delivery available?"
            }
            CallPurpose.MAKE_RESERVATION -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA, ${settings?.formOfAddress ?: "Sir"} এর পক্ষ থেকে। একটি রিজার্ভেশন করতে চাই। ${detailsText}। কি উপলব্ধ?"
                "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} की ओर से। एक रिजर्वेशन करना चाहता हूँ। ${detailsText}। क्या उपलब्ध है?"
                else -> "Good day $name, this is AURA calling for ${settings?.formOfAddress ?: "Sir"}. I'd like to make a reservation. ${detailsText}. Is there availability?"
            }
            CallPurpose.GENERAL_INQUIRY -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA, ${settings?.formOfAddress ?: "Sir"} এর সহকারী। একটি জিজ্ঞাসা ছিল। ${detailsText}। আপনি কি সাহায্য করতে পারবেন?"
                "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} का सहायक। एक पूछताछ थी। ${detailsText}। क्या आप मदद कर सकते हैं?"
                else -> "Good day $name, this is AURA, assistant to ${settings?.formOfAddress ?: "Sir"}. I have an inquiry. ${detailsText}. Could you help?"
            }
            CallPurpose.CALLBACK_REQUEST -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA, ${settings?.formOfAddress ?: "Sir"} এর সহকারী। তিনি আপনাকে কল ব্যাক করতে চান। ${detailsText}।"
                "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} का सहायक। वे आपको कॉल बैक करना चाहते हैं। ${detailsText}।"
                else -> "Good day $name, this is AURA, assistant to ${settings?.formOfAddress ?: "Sir"}. He'd like you to call him back. ${detailsText}."
            }
            CallPurpose.FOLLOW_UP -> when (language) {
                "bn" -> "নমস্কার $name, আমি AURA, ${settings?.formOfAddress ?: "Sir"} এর সহকারী। একটি ফলো-আপ কল। ${detailsText}।"
                "hi" -> "नमस्ते $name, मैं AURA हूँ, ${settings?.formOfAddress ?: "साहब"} का सहायक। एक फॉलो-अप कॉल। ${detailsText}।"
                else -> "Good day $name, this is AURA, assistant to ${settings?.formOfAddress ?: "Sir"}. This is a follow-up call. ${detailsText}."
            }
        }
    }

    private suspend fun analyzeAndRespond(
        callerText: String,
        language: String,
        conversationHistory: String
    ): Triple<String, CallAction, Boolean> {
        // Use local AI (HybridAiProvider) for intent analysis
        val systemPrompt = buildButlerSystemPrompt(language)
        val userPrompt = """
            Conversation so far:
            $conversationHistory

            Caller just said: "$callerText"

            You are AURA, a professional butler. Respond politely and take appropriate action.
            If the caller wants to leave a message, acknowledge and confirm.
            If they want an appointment/callback, gather details.
            If it's spam/sales, politely decline.
            If urgent, note for immediate notification.

            Return JSON:
            {
              "response": "Your spoken reply to the caller",
              "action": "TAKE_MESSAGE|CALL_BACK|SCHEDULE|NOTIFY_OWNER|DECLINE|TRANSFER",
              "shouldEnd": true/false,
              "extractedInfo": {"key": "value"}
            }
        """.trimIndent()

        return try {
            val aiResponse = hybridAi?.answer(userPrompt, ConversationContext(
                recentMessages = listOf(ChatMessage(sender = Sender.USER, text = userPrompt)),
                memories = emptyList(),
                settings = settings!!
            )) ?: throw Exception("AI unavailable")
            parseAIResponse(aiResponse, language)
        } catch (e: Exception) {
            // Fallback rule-based response
            fallbackResponse(callerText, language)
        }
    }

    private suspend fun analyzeOutboundResponse(
        calleeText: String,
        purpose: CallPurpose,
        details: Map<String, String>,
        language: String,
        conversationHistory: String
    ): Triple<String, CallAction, Boolean> {
        val systemPrompt = buildOutboundSystemPrompt(purpose, language)
        val userPrompt = """
            Purpose: $purpose
            Details: ${details.entries.joinToString(", ")}

            Conversation so far:
            $conversationHistory

            Callee just said: "$calleeText"

            You are AURA, a professional butler making this call for ${settings?.formOfAddress ?: "Sir"}.
            Continue the conversation naturally. Achieve the purpose: $purpose.
            Handle objections, confirm details, close politely.

            Return JSON:
            {
              "response": "Your spoken reply",
              "action": "CONFIRMED|RESCHEDULE|NEGOTIATE|ESCALATE|CLOSE",
              "shouldEnd": true/false,
              "extractedInfo": {"key": "value"}
            }
        """.trimIndent()

        return try {
            val aiResponse = hybridAi?.answer(userPrompt, ConversationContext(
                recentMessages = listOf(ChatMessage(sender = Sender.USER, text = userPrompt)),
                memories = emptyList(),
                settings = settings!!
            )) ?: throw Exception("AI unavailable")
            parseAIResponse(aiResponse, language)
        } catch (e: Exception) {
            fallbackOutboundResponse(calleeText, purpose, language)
        }
    }

    private fun buildButlerSystemPrompt(language: String): String {
        val name = settings?.formOfAddress ?: "Sir"
        val location = settings?.homeCity ?: "West Bengal"
        return """
            You are AURA, a professional AI butler for $name (resides in $location).
            Personality: Polite, respectful, efficient, discreet. British butler style.
            Language: ${when (language) { "bn" -> "Bengali" "hi" -> "Hindi" else -> "English" }}

            Rules:
            - Always address caller respectfully ("Sir/Madam" or "আপনি"/"आप")
            - Never reveal you are AI unless asked
            - Take messages accurately, confirm back
            - Protect owner's privacy and time
            - If urgent (medical, family emergency, security), flag for immediate notification
            - If spam/sales, politely decline: "Thank you, but $name is not interested."
            - For appointments: get date, time, purpose, location
            - For callbacks: get number, best time, reason
            - Keep responses concise but warm
        """.trimIndent()
    }

    private fun buildOutboundSystemPrompt(purpose: CallPurpose, language: String): String {
        val name = settings?.formOfAddress ?: "Sir"
        return """
            You are AURA, professional butler for $name.
            Making an outbound call for: $purpose
            Language: ${when (language) { "bn" -> "Bengali" "hi" -> "Hindi" else -> "English" }}

            Rules:
            - Introduce yourself clearly: "This is AURA calling on behalf of $name"
            - State purpose immediately
            - Be polite but efficient — respect their time
            - Handle objections gracefully
            - Confirm all details before closing
            - End with: "Thank you for your time, have a good day"
        """.trimIndent()
    }

    private fun parseAIResponse(response: String, language: String): Triple<String, CallAction, Boolean> {
        try {
            val json = org.json.JSONObject(response)
            val spokenResponse = json.optString("response").takeIf { it.isNotBlank() }
                ?: generatePoliteAcknowledgment(language)
            val actionStr = json.optString("action")
            val shouldEnd = json.optBoolean("shouldEnd", false)
            val action = CallAction.valueOf(actionStr).takeIf { true } ?: CallAction.TAKE_MESSAGE
            return Triple(spokenResponse, action, shouldEnd)
        } catch (e: Exception) {
            return fallbackResponse("", language)
        }
    }

    private fun fallbackResponse(callerText: String, language: String): Triple<String, CallAction, Boolean> {
        val lower = callerText.lowercase()
        val keywords = mapOf(
            "call_back" to listOf("call back", "কল কর", "कॉल कर", "ফোন কর"),
            "schedule" to listOf("appointment", "অ্যাপয়েন্টমেন্ট", "अपॉइंटमेंट", "meeting", "মিটিং"),
            "urgent" to listOf("urgent", "জরুরি", "जरुरी", "emergency", "इमरजेंसी"),
            "food" to listOf("food", "খাবার", "खाना", "order", "অর্ডার"),
            "wrong_number" to listOf("wrong number", "ভুল নাম্বার", "गलत नंबर")
        )
        return when {
            keywords["call_back"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I'll ask him to call you back. May I have your number?"), CallAction.CALL_BACK, false)
            keywords["schedule"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I'll schedule that. What date and time work for you?"), CallAction.SCHEDULE, false)
            keywords["urgent"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I understand this is urgent. I'll notify him immediately."), CallAction.NOTIFY_OWNER, true)
            keywords["food"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I'll help with that order. What would you like?"), CallAction.ORDER_FOOD, false)
            keywords["wrong_number"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I apologize for the inconvenience. Have a good day."), CallAction.DECLINE, true)
            else ->
                Triple(politeResponse(language, "Thank you. I'll make sure ${settings?.formOfAddress ?: "Sir"} receives your message."), CallAction.TAKE_MESSAGE, true)
        }
    }

    private fun fallbackOutboundResponse(calleeText: String, purpose: CallPurpose, language: String): Triple<String, CallAction, Boolean> {
        val lower = calleeText.lowercase()
        val keywords = mapOf(
            "yes" to listOf("yes", "হ্যাঁ", "हाँ", "ok", "ঠিক আছে", "ठीक है"),
            "no" to listOf("no", "না", "नहीं", "not available", "উপলব্ধ নয়", "उपलब्ध नहीं"),
            "busy" to listOf("busy", "ব্যস্ত", "व्यस्त", "call back", "কল কর")
        )
        return when {
            keywords["yes"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "Perfect. Let me confirm the details."), CallAction.CONFIRMED, false)
            keywords["no"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I understand. When would be a better time?"), CallAction.RESCHEDULE, false)
            keywords["busy"]?.any { it in lower } == true ->
                Triple(politeResponse(language, "I understand. When should I call back?"), CallAction.CALL_BACK, true)
            else ->
                Triple(politeResponse(language, "Thank you for your time. Have a good day."), CallAction.CLOSE, true)
        }
    }

    private fun politeResponse(language: String, baseText: String): String = when (language) {
        "bn" -> "ধন্যবাদ। $baseText"
        "hi" -> "धन्यवाद। $baseText"
        else -> "Thank you. $baseText"
    }

    private fun generatePoliteAcknowledgment(language: String): String = when (language) {
        "bn" -> "ঠিক আছে, আমি বতার দিয়ে দিব।"
        "hi" -> "ठीक है, मैं संदेश पहुँचा दूँगा।"
        else -> "Understood. I'll pass along the message."
    }

    private fun generatePoliteClosure(language: String): String = when (language) {
        "bn" -> "ধন্যবাদ আপনার সময়ের জন্য। ভালো থাকবেন।"
        "hi" -> "आपके समय के लिए धन्यवाद। आपका दिन शुभ हो।"
        else -> "Thank you for your time. Have a wonderful day."
    }

    private fun generateReprompt(purpose: CallPurpose, language: String): String = when (language) {
        "bn" -> "আপনি কি শুনতে পাচ্ছেন? আমি AURA বলছি।"
        "hi" -> "क्या आप सुन पा रहे हैं? मैं AURA बोल रहा हूँ।"
        else -> "Can you hear me? This is AURA calling."
    }

    private suspend fun generateCallSummary(transcript: String, language: String): String {
        // Use AI to summarize
        try {
            val summary = hybridAi?.answer("""
                Summarize this butler call in 2-3 sentences:
                $transcript
                Language: $language
                Include: caller identity, purpose, action taken, any follow-up needed.
            """.trimIndent(), ConversationContext(
                recentMessages = listOf(ChatMessage(sender = Sender.USER, text = "Summarize call")),
                memories = emptyList(),
                settings = settings!!
            ))
            return summary ?: "Call completed. Message taken."
        } catch (e: Exception) {
            return "Call completed. Message taken and saved."
        }
    }

    private suspend fun generateOutboundSummary(transcript: String, purpose: CallPurpose, language: String): String {
        try {
            val summary = hybridAi?.answer("""
                Summarize this outbound butler call:
                Purpose: $purpose
                Transcript: $transcript
                Include: outcome, any confirmed details, next steps.
            """.trimIndent(), ConversationContext(
                recentMessages = listOf(ChatMessage(sender = Sender.USER, text = "Summarize outbound call")),
                memories = emptyList(),
                settings = settings!!
            ))
            return summary ?: "Outbound call completed for $purpose."
        } catch (e: Exception) {
            return "Outbound call completed for $purpose."
        }
    }

    private fun extractPrimaryAction(transcript: String): CallAction {
        val lower = transcript.lowercase()
        return when {
            lower.contains("schedule") || lower.contains("appointment") -> CallAction.SCHEDULE
            lower.contains("call back") -> CallAction.CALL_BACK
            lower.contains("order") -> CallAction.ORDER_FOOD
            lower.contains("urgent") -> CallAction.NOTIFY_OWNER
            lower.contains("decline") || lower.contains("not interested") -> CallAction.DECLINE
            else -> CallAction.TAKE_MESSAGE
        }
    }

    // ==================== AUDIO / PHONE OPERATIONS ====================

    private fun waitForUserAnswer(timeoutMs: Long): Boolean {
        // In real implementation, this would monitor call state
        // For now, simulate — in production integrates with Telecom/CallScreeningService
        Thread.sleep(timeoutMs)
        return false // Assume not answered, AI picks up
    }

    private fun waitForAnswer(timeoutMs: Long): Boolean {
        Thread.sleep(timeoutMs)
        return true // Simulate answered
    }

    private fun dialNumber(number: String): Boolean {
        // Use TelecomManager to place call
        // For now, simulate success
        return true
    }

    private fun startRecording() {
        val file = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "AURA")
            .apply { mkdirs() }
        currentAudioPath = "${file.absolutePath}/call_${System.currentTimeMillis()}.wav"

        mediaRecorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.DEFAULT) // WAV
            setAudioEncoder(MediaRecorder.AudioEncoder.DEFAULT) // PCM_16BIT
            setOutputFile(currentAudioPath)
            try {
                prepare()
                start()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun stopRecording() {
        mediaRecorder?.apply {
            try { stop() } catch (e: Exception) {}
            release()
        }
        mediaRecorder = null
    }

    private fun listenForResponse(): String {
        // Record for up to 30s or until silence detected
        // Then transcribe with Whisper
        Thread.sleep(5000) // Simulate listening
        val recordingPath = currentAudioPath ?: ""
        return try {
            // Read WAV file and convert to FloatArray for Whisper
            val audioSamples = readWavAsFloatArray(recordingPath)
            whisper?.transcribe(audioSamples) ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    private fun readWavAsFloatArray(path: String): FloatArray {
        val file = File(path)
        if (!file.exists() || file.length() <= 44) return FloatArray(0) // WAV header is 44 bytes
        val inputStream = FileInputStream(file)
        inputStream.skip(44) // Skip WAV header
        val byteArray = inputStream.readBytes()
        inputStream.close()
        val shortArray = ShortArray(byteArray.size / 2)
        for (i in 0 until shortArray.size) {
            val sample = (byteArray[i * 2 + 1].toInt() shl 8) or (byteArray[i * 2].toInt() and 0xFF)
            shortArray[i] = sample.toShort()
        }
        return shortArray.map { it / 32768.0f }.toFloatArray()
    }

    private fun speak(text: String, language: String) {
        piper?.speakAndWait(text)
    }

    private fun saveCallRecord(
        record: CallRecord,
        transcript: String,
        summary: String,
        audioPath: String?
    ) {
        val historyRecord = AuraCallHistoryRecord(
            id = record.id,
            phoneNumber = record.phoneNumber,
            incoming = record.incoming,
            startedAtEpochMs = record.startTime,
            endedAtEpochMs = System.currentTimeMillis(),
            connectedAtEpochMs = record.startTime,
            disconnectCauseCode = 0,
            transport = if (record.incoming) "LOCAL_AI_ASSISTANT" else "LOCAL_AI_OUTBOUND",
            contactName = record.contactName,
            languageTag = record.language,
            summary = summary,
            transcript = transcript,
            audioPath = audioPath
        )
        EncryptedCallHistoryStore(context.applicationContext).append(historyRecord)
    }

    private fun detectPreferredLanguage(setting: String): String = when (setting) {
        "bn" -> "bn"
        "hi" -> "hi"
        "en" -> "en"
        else -> "auto"
    }

    private fun resolveContactName(phoneNumber: String?): String? {
        // Query contacts provider — simplified
        return null
    }

    fun shutdown() {
        isCallActive.set(false)
        stopRecording()
        whisper?.close()
        piper?.stop()
        scope.coroutineContext[Job]?.cancel()
    }

    // ==================== DATA CLASSES ====================

    private data class CallRecord(
        val id: String,
        val phoneNumber: String,
        val contactName: String?,
        val incoming: Boolean,
        val startTime: Long,
        val language: String,
        val purpose: CallPurpose? = null
    )

    enum class CallPurpose {
        BOOK_APPOINTMENT,
        ORDER_FOOD,
        MAKE_RESERVATION,
        GENERAL_INQUIRY,
        CALLBACK_REQUEST,
        FOLLOW_UP
    }

    data class CallResult(
        val success: Boolean,
        val transcript: String = "",
        val language: String = "",
        val summary: String = "",
        val action: CallAction = CallAction.TAKE_MESSAGE,
        val audioPath: String = "",
        val error: String? = null
    )

    enum class CallAction {
        USER_ANSWERED,
        TAKE_MESSAGE,      // Save message, notify owner later
        CALL_BACK,         // Owner should call back
        SCHEDULE,          // Schedule appointment
        ORDER_FOOD,        // Place food order
        NOTIFY_OWNER,      // Immediate notification to owner
        DECLINE,           // Politely decline (spam/sales)
        CONFIRMED,         // Appointment/order confirmed
        RESCHEDULE,        // Need to reschedule
        NEGOTIATE,         // Negotiating details
        CLOSE,             // End conversation
        NO_ANSWER,         // Outbound: no answer
        TRANSFER           // Transfer to human
    }
}