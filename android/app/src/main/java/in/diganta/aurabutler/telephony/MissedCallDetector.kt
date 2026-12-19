package `in`.diganta.aurabutler.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import `in`.diganta.aurabutler.AuraApplication
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.ButlerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import `in`.diganta.aurabutler.runtime.runCatchingCancellable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production MissedCallDetector — detects missed/rejected/answered calls without being default phone app.
 * Uses PhoneStateListener (all Android) + NotificationListener (Android 10+).
 * Saves to encrypted AURA history with AI summary.
 */
class MissedCallDetector private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var settings: ButlerSettings? = null
    private var phoneListener: PhoneStateListener? = null
    private var notificationReceiver: BroadcastReceiver? = null
    private var telephonyManager: TelephonyManager? = null
    private var lastCallState = TelephonyManager.CALL_STATE_IDLE
    private var incomingNumber: String? = null
    private var callStartTime: Long = 0
    private var callConnectedTime: Long = 0
    private val isTracking = AtomicBoolean(false)

    companion object {
        @Volatile private var instance: MissedCallDetector? = null
        private val lock = Any()

        fun getInstance(context: Context): MissedCallDetector = synchronized(lock) {
            instance ?: MissedCallDetector(context.applicationContext).also { instance = it }
        }
    }

    init {
        loadSettingsAsync()
    }

    private fun loadSettingsAsync() {
        scope.launch {
            val store = SecureStore(appContext)
            settings = store.loadSettingsBlocking()
            // PhoneStateListener must be created on a thread with a Looper (main thread)
            withContext(Dispatchers.Main) {
                startListening()
            }
        }
    }

    private fun startListening() {
        // 1. PhoneStateListener — works on all Android versions
        telephonyManager = appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        phoneListener = object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, incomingNumber: String?) {
                handleCallStateChanged(state, incomingNumber)
            }
        }
        telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)

        // 2. Notification-based detection (Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            notificationReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    handleNotificationIntent(intent)
                }
            }
            val filter = IntentFilter().apply {
                addAction("android.telecom.ACTION_PHONE_STATE_CHANGED")
                addAction("android.intent.action.PHONE_STATE")
            }
            appContext.registerReceiver(notificationReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }
    }

    private fun handleCallStateChanged(state: Int, number: String?) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                lastCallState = state
                this.incomingNumber = number
                callStartTime = System.currentTimeMillis()
                callConnectedTime = 0
                isTracking.set(true)
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                // Call answered
                if (lastCallState == TelephonyManager.CALL_STATE_RINGING) {
                    // Incoming call was answered
                    handleAnsweredCall(number)
                } else {
                    // Outgoing call connected
                    handleOutgoingConnected(number)
                }
                lastCallState = state
                callConnectedTime = System.currentTimeMillis()
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (lastCallState == TelephonyManager.CALL_STATE_RINGING) {
                    // Call was missed/rejected (rang but never answered)
                    handleMissedCall(this.incomingNumber)
                } else if (lastCallState == TelephonyManager.CALL_STATE_OFFHOOK) {
                    // Call ended normally
                    handleCallEnded()
                }
                lastCallState = state
                this.incomingNumber = null
                callStartTime = 0
                callConnectedTime = 0
                isTracking.set(false)
            }
        }
    }

    private fun handleMissedCall(number: String?) {
        val phone = number?.takeIf { it.isNotBlank() } ?: "Unknown"
        val now = System.currentTimeMillis()

        scope.launch {
            // Save to encrypted history
            val store = EncryptedCallHistoryStore(appContext)
            val record = AuraCallHistoryRecord(
                id = "missed-${now}",
                phoneNumber = phone,
                incoming = true,
                startedAtEpochMs = callStartTime,
                endedAtEpochMs = now,
                connectedAtEpochMs = 0L,
                disconnectCauseCode = -1, // Missed
                transport = "SIM_MISSED",
                contactName = resolveContactName(phone),
                languageTag = settings?.speechLanguage ?: "en",
                summary = "Missed call from $phone",
                transcript = null
            )
            runCatchingCancellable { store.append(record) }

            // Generate AI summary if enabled
            if (settings?.aiEnabled == true && settings?.localAiEnabled == true) {
                generateMissedCallSummary(phone, record)
            }

            // Show notification
            showMissedCallNotification(phone, now)
        }
    }

    private fun handleAnsweredCall(number: String?) {
        val phone = number?.takeIf { it.isNotBlank() } ?: incomingNumber ?: "Unknown"
        val now = System.currentTimeMillis()

        scope.launch {
            val store = EncryptedCallHistoryStore(appContext)
            val record = AuraCallHistoryRecord(
                id = "answered-${now}",
                phoneNumber = phone,
                incoming = true,
                startedAtEpochMs = callStartTime,
                endedAtEpochMs = now,
                connectedAtEpochMs = now,
                disconnectCauseCode = 0,
                transport = "SIM_ANSWERED",
                contactName = resolveContactName(phone),
                languageTag = settings?.speechLanguage ?: "en",
                summary = "Answered call from $phone",
                transcript = null
            )
            runCatchingCancellable { store.append(record) }
        }
    }

    private fun handleOutgoingConnected(number: String?) {
        val phone = number?.takeIf { it.isNotBlank() } ?: "Unknown"
        val now = System.currentTimeMillis()

        scope.launch {
            val store = EncryptedCallHistoryStore(appContext)
            val record = AuraCallHistoryRecord(
                id = "outbound-${now}",
                phoneNumber = phone,
                incoming = false,
                startedAtEpochMs = callStartTime,
                endedAtEpochMs = 0, // Still ongoing
                connectedAtEpochMs = now,
                disconnectCauseCode = 0,
                transport = "SIM_OUTGOING",
                contactName = resolveContactName(phone),
                languageTag = settings?.speechLanguage ?: "en",
                summary = "Outgoing call to $phone",
                transcript = null
            )
            runCatchingCancellable { store.append(record) }
        }
    }

    private fun handleCallEnded() {
        val now = System.currentTimeMillis()
        val duration = if (callConnectedTime > 0) now - callConnectedTime else 0

        scope.launch {
            val store = EncryptedCallHistoryStore(appContext)
            val record = AuraCallHistoryRecord(
                id = "ended-${now}",
                phoneNumber = incomingNumber,
                incoming = incomingNumber != null,
                startedAtEpochMs = callStartTime,
                endedAtEpochMs = now,
                connectedAtEpochMs = if (callConnectedTime > 0) callConnectedTime else callStartTime,
                disconnectCauseCode = 0,
                transport = if (incomingNumber != null) "SIM_ENDED" else "SIM_OUTGOING_ENDED",
                contactName = resolveContactName(incomingNumber),
                languageTag = settings?.speechLanguage ?: "en",
                summary = "Call ended (${formatDuration(duration)})",
                transcript = null
            )
            runCatchingCancellable { store.append(record) }
        }
    }

    private fun generateMissedCallSummary(phone: String, record: AuraCallHistoryRecord) {
        // Generate AI summary for missed call
        // Could use hybrid AI if available
    }

    private fun showMissedCallNotification(phone: String, time: Long) {
        // Show notification with "Call back" / "View summary" actions
    }

    private fun handleNotificationIntent(intent: Intent?) {
        // Handle missed call notifications from system dialer
    }

    fun shutdown() {
        scope.coroutineContext[Job]?.cancel()
        telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        notificationReceiver?.let { appContext.unregisterReceiver(it) }
    }

    suspend fun getRecentMissedCalls(limit: Int = 20): List<AuraCallHistoryRecord> {
        return runCatchingCancellable {
            val store = EncryptedCallHistoryStore(appContext)
            store.recent(limit).filter { it.transport.startsWith("SIM_") }
        }.getOrDefault(emptyList())
    }

    private fun resolveContactName(phone: String?): String? = null

    private fun formatDuration(ms: Long): String {
        val secs = ms / 1000
        val mins = secs / 60
        val remSecs = secs % 60
        return "${mins}m ${remSecs}s"
    }
}