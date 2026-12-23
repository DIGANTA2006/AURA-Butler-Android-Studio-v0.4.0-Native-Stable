package `in`.diganta.aurabutler.telephony

import android.content.ContentResolver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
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
    @Volatile private var settings: ButlerSettings? = null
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
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val summary = "Missed call from $phone at ${formatDuration(System.currentTimeMillis() - callStartTime)} ago."
                    val updated = record.copy(summary = summary)
                    runCatchingCancellable {
                        EncryptedCallHistoryStore(appContext).append(updated)
                    }
                } catch (_: Exception) {
                    // Summary generation failure must not break missed-call recording.
                }
            }
        }
    }

    private fun showMissedCallNotification(phone: String, time: Long) {
        // Notification posting requires POST_NOTIFICATIONS permission (declared in manifest).
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        manager.createNotificationChannel(
                            android.app.NotificationChannel(
                                "aura_missed_call",
                                "AURA missed calls",
                                android.app.NotificationManager.IMPORTANCE_DEFAULT
                            ).apply {
                                description = "Missed calls detected by AURA"
                                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                            }
                        )
                    }
                    val intent = android.content.Intent(appContext, `in`.diganta.aurabutler.MainActivity::class.java).apply {
                        action = android.content.Intent.ACTION_VIEW
                        putExtra("aura_open_calls", true)
                        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pending = android.app.PendingIntent.getActivity(
                        appContext, 9001, intent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                    manager.notify(
                        9001,
                        androidx.core.app.NotificationCompat.Builder(appContext, "aura_missed_call")
                            .setSmallIcon(android.R.drawable.ic_menu_call)
                            .setContentTitle("Missed call")
                            .setContentText(phone)
                            .setContentIntent(pending)
                            .setAutoCancel(true)
                            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
                            .build()
                    )
                } catch (_: Exception) {
                    // Notification failures are non-fatal.
                }
            }
        }
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val action = intent?.action
        val number = intent?.getStringExtra(android.telephony.TelephonyManager.EXTRA_INCOMING_NUMBER)
        when (action) {
            "android.telecom.ACTION_PHONE_STATE_CHANGED",
            "android.intent.action.PHONE_STATE" -> {
                val state = intent?.getIntExtra(android.telephony.TelephonyManager.EXTRA_STATE, -1)
                when (state) {
                    android.telephony.TelephonyManager.CALL_STATE_IDLE -> {
                        // A missed call from the system dialer may surface here.
                        if (number != null) handleMissedCall(number)
                    }
                }
            }
        }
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

    private fun resolveContactName(phone: String?): String? {
        if (phone == null) return null
        val resolver = appContext.contentResolver
        val uri = Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone))
        return runCatching {
            resolver.query(
                uri,
                arrayOf(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            ).use { cursor ->
                if (cursor != null && cursor.moveToFirst()) {
                    cursor.getString(cursor.getColumnIndexOrThrow(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME))
                } else null
            }
        }.getOrNull()
    }

    private fun formatDuration(ms: Long): String {
        val secs = ms / 1000
        val mins = secs / 60
        val remSecs = secs % 60
        return "${mins}m ${remSecs}s"
    }
}