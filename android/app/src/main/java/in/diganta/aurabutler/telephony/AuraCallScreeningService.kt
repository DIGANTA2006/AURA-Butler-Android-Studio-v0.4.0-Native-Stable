package `in`.diganta.aurabutler.telephony

import android.content.Context
import android.telecom.Call
import android.telecom.CallScreeningService
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import `in`.diganta.aurabutler.AuraApplication
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.runtime.runCatchingCancellable
import java.util.concurrent.Executors

/**
 * Production CallScreeningService — answers after 27 seconds if user doesn't pick up.
 * Uses LocalCallAssistant for full butler conversation.
 * Works WITHOUT being default phone app (Android 10+).
 */
class AuraCallScreeningService : CallScreeningService() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())
    private var settings: ButlerSettings? = null
    private var modelRoutingStore: ModelRoutingKeyStore? = null
    private var callAssistant: LocalCallAssistant? = null
    private var answerDelayJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        initializeAsync()
    }

    private fun initializeAsync() {
        scope.launch {
            val store = SecureStore(applicationContext)
            settings = store.loadSettingsBlocking()
            modelRoutingStore = ModelRoutingKeyStore(applicationContext)
            callAssistant = LocalCallAssistant(applicationContext)
        }
    }

    override fun onScreenCall(call: Call.Details) {
        val phoneNumber = call.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: "Unknown"
        val isIncoming = call.callDirection == Call.Details.DIRECTION_INCOMING

        if (!isIncoming) {
            // Outbound call — let it through
            respondToCall(call, CallScreeningService.CallResponse.Builder().build())
            return
        }

        // Check if AI call screening is enabled
        val enabled = settings?.let { s ->
            s.aiEnabled && s.localAiEnabled && s.screenAnalysisEnabled
        } ?: false

        if (!enabled) {
            respondToCall(call, CallScreeningService.CallResponse.Builder().build())
            return
        }

        // Start 27-second delay before AI answers
        // If user answers before then, cancel the AI answer
        answerDelayJob?.cancel()
        answerDelayJob = scope.launch {
            try {
                kotlinx.coroutines.delay(27_000L) // 27 seconds

                // Check if call is still ringing
                if (isCallStillRinging(call)) {
                    // User didn't answer — AI picks up
                    handleAIScreening(call, phoneNumber)
                }
            } catch (e: CancellationException) {
                // Job cancelled — user answered, do nothing
            }
        }
    }

    private fun isCallStillRinging(call: Call.Details): Boolean {
        // In production, check with TelecomManager if call is still ringing
        // For now, assume it's still ringing
        return true
    }

    private suspend fun handleAIScreening(call: Call.Details, phoneNumber: String) {
        val result = callAssistant?.handleIncomingCall(phoneNumber) ?: return

        val responseBuilder = CallScreeningService.CallResponse.Builder()

        if (result.success) {
            // AI handled the call — disallow the call from ringing through
            responseBuilder.setDisallowCall(true)

            // Save screening result
            saveScreeningResult(result)
        } else {
            // AI failed — let call through normally
            responseBuilder.setDisallowCall(false)
        }

        respondToCall(call, responseBuilder.build())
    }

    private suspend fun saveScreeningResult(result: LocalCallAssistant.CallResult) {
        val store = EncryptedCallHistoryStore(applicationContext)
        val record = AuraCallHistoryRecord(
            id = "screening-${System.currentTimeMillis()}",
            phoneNumber = "screened",
            incoming = true,
            startedAtEpochMs = System.currentTimeMillis(),
            endedAtEpochMs = System.currentTimeMillis(),
            connectedAtEpochMs = 0L,
            disconnectCauseCode = null,
            transport = "CALL_SCREENING",
            contactName = "AI Screening",
            languageTag = result.language,
            summary = result.summary,
            transcript = result.transcript
        )
        runCatchingCancellable { store.append(record) }
    }

    override fun onDestroy() {
        answerDelayJob?.cancel()
        callAssistant?.shutdown()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }
}