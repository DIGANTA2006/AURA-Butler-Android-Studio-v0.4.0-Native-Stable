package `in`.diganta.aurabutler.callassistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.MainActivity
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.model.CallAssistantSettings
import `in`.diganta.aurabutler.model.CallReport
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.data.SecureStore
import java.util.concurrent.ConcurrentHashMap

const val CA_ACTION_START = "in.diganta.aurabutler.callassistant.START"
const val CA_ACTION_STOP = "in.diganta.aurabutler.callassistant.STOP"
const val CA_ACTION_TAKE_OVER = "in.diganta.aurabutler.callassistant.TAKE_OVER"
const val CA_ACTION_END_CALL = "in.diganta.aurabutler.callassistant.END_CALL"
const val CA_ACTION_PLAY_RECORDING = "in.diganta.aurabutler.callassistant.PLAY_RECORDING"
const val CA_ACTION_ANSWER_NOW = "in.diganta.aurabutler.callassistant.ANSWER_NOW"
const val CA_ACTION_START_OUTBOUND_BOOKING = "in.diganta.aurabutler.callassistant.START_OUTBOUND_BOOKING"
private const val CA_EXTRA_PHONE = "outbound_phone"
private const val CA_EXTRA_PURPOSE = "outbound_purpose"
private const val CA_EXTRA_LANGUAGE = "outbound_language"
private const val CA_EXTRA_DATE_TIME = "outbound_date_time"
private const val CA_EXTRA_RECIPIENT = "outbound_recipient"

private data class OutboundBookingRequest(
    val phone: String,
    val purpose: String,
    val language: String,
    val preferredDateTime: String?,
    val recipientName: String?
)

/**
 * Foreground microphone service for the Call Assistant.
 *
 * Registers TelephonyCallback (API 31+) with a PhoneStateListener fallback
 * (API 26–30) to monitor ringing calls. When a call rings and the assistant is
 * enabled, it starts the 27-second auto-answer timer (configurable 10–45s),
 * cancelling immediately if the user answers, rejects, or the caller hangs up.
 *
 * Coordinates with WakeWordService: pauses KWS/mic before call audio starts and
 * restores its prior state after hangup so there is never an AudioRecord
 * conflict.
 *
 * Never requests ROLE_DIALER and never replaces the default Phone app.
 */
class CallAssistantService : Service() {
    private companion object {
        const val TAG = "CallAssistantService"
        const val NOTIFICATION_ID = 3202
        const val CHANNEL_ID = "aura_call_assistant_service"
    }

    @Volatile private var engine: CallAssistantEngine? = null
    @Volatile private var callAssistantSettings: CallAssistantSettings = CallAssistantConfig.defaultSettings
    @Volatile private var ownerSettings: ButlerSettings = ButlerSettings()
    @Volatile private var hybridAiProvider: HybridAiProvider? = null
    @Volatile private var pendingOutboundBooking: OutboundBookingRequest? = null

    private val telephonyManager by lazy(LazyThreadSafetyMode.NONE) {
        getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    }

    // API 31+ TelephonyCallback registration
    @Volatile private var telephonyCallback: TelephonyCallback? = null
    @Volatile private var telephonyCallbackRegistrant: Any? = null

    // API 26–30 PhoneStateListener fallback
    @Volatile private var phoneStateListener: android.telephony.PhoneStateListener? = null

    private val callStateByCall = ConcurrentHashMap<String, Int>()
    @Volatile private var ringSessionId: String? = null

    private lateinit var mainHandler: Handler

    override fun onCreate() {
        super.onCreate()
        mainHandler = Handler(Looper.getMainLooper())
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            CA_ACTION_START -> startAssistant()
            null -> {
                loadSettings()
                if (callAssistantSettings.enabled) {
                    startAssistant()
                } else {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
            }
            CA_ACTION_STOP -> {
                stopAssistant()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            CA_ACTION_TAKE_OVER -> engine?.requestTakeOver()
            CA_ACTION_ANSWER_NOW -> engine?.answerRingingNow()
            CA_ACTION_END_CALL -> engine?.hangUpCall()
            CA_ACTION_START_OUTBOUND_BOOKING -> {
                if (engine == null) startAssistant()
                val phone = intent?.getStringExtra(CA_EXTRA_PHONE).orEmpty()
                val purpose = intent?.getStringExtra(CA_EXTRA_PURPOSE).orEmpty()
                val language = intent?.getStringExtra(CA_EXTRA_LANGUAGE) ?: "en"
                val preferredDateTime = intent?.getStringExtra(CA_EXTRA_DATE_TIME)
                val recipientName = intent?.getStringExtra(CA_EXTRA_RECIPIENT)
                if (phone.isNotBlank() && purpose.isNotBlank()) {
                    pendingOutboundBooking = OutboundBookingRequest(
                        phone = phone,
                        purpose = purpose,
                        language = language,
                        preferredDateTime = preferredDateTime,
                        recipientName = recipientName
                    )
                } else {
                    Log.w(TAG, "Outbound booking request was missing a phone number or purpose.")
                }
            }
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                serviceNotification("Call Assistant ready"),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else 0
            )
        }
        pendingOutboundBooking?.let { request ->
            pendingOutboundBooking = null
            engine?.startOutboundBooking(
                phoneNumber = request.phone,
                purpose = request.purpose,
                language = request.language,
                preferredDateTime = request.preferredDateTime,
                recipientName = request.recipientName
            )
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopTelephonyMonitoring()
        engine?.endCall()
        engine = null
        super.onDestroy()
    }

    // ================= Start / stop =================

    private fun startAssistant() {
        stopAssistant()
        loadSettings()
        engine = CallAssistantEngine(
            context = applicationContext,
            settings = callAssistantSettings,
            hybridAiProvider = hybridAiProvider,
            ownerSettings = ownerSettings,
            onCallEnded = { report ->
                mainHandler.post {
                    onAssistantCallEnded(report)
                }
            }
        )
        startTelephonyMonitoring()
        Log.i(TAG, "Call Assistant started")
    }

    private fun stopAssistant() {
        stopTelephonyMonitoring()
        engine?.endCall()
        engine = null
    }

    private fun loadSettings() {
        // Read the settings the Settings screen saved. Fall back to defaults if the store cannot be read.
        ownerSettings = runCatching {
            SecureStore(applicationContext).loadSettings()
        }.getOrDefault(ButlerSettings())
        callAssistantSettings = ownerSettings.callAssistant
        hybridAiProvider = HybridAiProvider(
            modelRoutingKeyStore = ModelRoutingKeyStore(applicationContext)
        )
    }

    // ================= Telephony monitoring =================

    private fun startTelephonyMonitoring() {
        val hasAnswerPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED
        val hasPhoneState = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPhoneState || (callAssistantSettings.enabled && !hasAnswerPermission)) {
            Log.w(
                TAG,
                if (callAssistantSettings.enabled) {
                    "Incoming auto-answer requires READ_PHONE_STATE and ANSWER_PHONE_CALLS."
                } else {
                    "Outbound AI calls require READ_PHONE_STATE. The default Phone app remains unchanged."
                }
            )
            stopTelephonyMonitoring()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startTelephonyCallback()
        } else {
            startPhoneStateListener()
        }
    }

    private fun stopTelephonyMonitoring() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopTelephonyCallback()
        stopPhoneStateListener()
    }

    @RequiresApi(31)
    private fun startTelephonyCallback() {
        telephonyCallback = object : TelephonyCallback(),
            TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                // TelephonyCallback delivers TelephonyManager.CALL_STATE_* values, not android.telecom.Call.STATE_*.
                val callId: String? = if (state == android.telephony.TelephonyManager.CALL_STATE_RINGING) {
                    "cb_${System.currentTimeMillis()}".also { ringSessionId = it }
                } else if (state == android.telephony.TelephonyManager.CALL_STATE_IDLE) {
                    ringSessionId = null
                    null
                } else {
                    ringSessionId
                }
                callStateByCall[callId ?: "cb_untracked"] = state
                when (state) {
                    android.telephony.TelephonyManager.CALL_STATE_RINGING -> {
                        mainHandler.post {
                            engine?.onCallRinging(callId ?: "cb_untracked", null, null)
                        }
                    }
                    android.telephony.TelephonyManager.CALL_STATE_OFFHOOK -> {
                        mainHandler.post {
                            engine?.onCallActive(callId)
                        }
                    }
                    android.telephony.TelephonyManager.CALL_STATE_IDLE -> {
                        mainHandler.post {
                            engine?.onCallEndedByTelecom()
                        }
                        callStateByCall.remove(callId ?: "cb_untracked")
                    }
                }
            }
        }
        val executor: java.util.concurrent.Executor = java.util.concurrent.Executor { command ->
            mainHandler.post(command)
        }
        try {
            telephonyManager.registerTelephonyCallback(executor, telephonyCallback ?: return)
            telephonyCallbackRegistrant = telephonyCallback
        } catch (e: SecurityException) {
            Log.w(TAG, "registerTelephonyCallback denied", e)
            startPhoneStateListener()
        }
    }

    @RequiresApi(31)
    private fun stopTelephonyCallback() {
        telephonyCallbackRegistrant?.let { registrant ->
            runCasting { telephonyManager.unregisterTelephonyCallback(registrant as TelephonyCallback) }
        }
        telephonyCallbackRegistrant = null
        telephonyCallback = null
    }

    @Suppress("DEPRECATION")
    private fun startPhoneStateListener() {
        phoneStateListener = object : android.telephony.PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                val callId: String? = if (state == android.telephony.TelephonyManager.CALL_STATE_RINGING) {
                    "psl_${System.currentTimeMillis()}".also { ringSessionId = it }
                } else if (state == android.telephony.TelephonyManager.CALL_STATE_IDLE) {
                    ringSessionId = null
                    null
                } else {
                    ringSessionId
                }
                when (state) {
                    android.telephony.TelephonyManager.CALL_STATE_RINGING -> {
                        mainHandler.post {
                            engine?.onCallRinging(callId ?: "psl_untracked", phoneNumber, null)
                        }
                    }
                    android.telephony.TelephonyManager.CALL_STATE_OFFHOOK -> {
                        mainHandler.post {
                            engine?.onCallActive(callId)
                        }
                    }
                    android.telephony.TelephonyManager.CALL_STATE_IDLE -> {
                        mainHandler.post {
                            engine?.onCallEndedByTelecom()
                        }
                    }
                }
            }
        }
        try {
            telephonyManager.listen(phoneStateListener, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
        } catch (e: SecurityException) {
            Log.w(TAG, "PhoneStateListener denied", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun stopPhoneStateListener() {
        phoneStateListener?.let {
            runCasting { telephonyManager.listen(it, android.telephony.PhoneStateListener.LISTEN_NONE) }
        }
        phoneStateListener = null
    }

    // ================= Call lifecycle callbacks from engine =================

    private fun onAssistantCallEnded(report: CallReport) {
        showCallReportNotification(report)
        Log.i(TAG, "Call assistant call ended: ${report.callType} ${report.durationSeconds}s")
    }

    private fun showCallReportNotification(report: CallReport) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channelId = "aura_call_reports"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "AURA call reports",
                    NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Post-call summaries and recordings from AURA Call Assistant"
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
            )
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("aura_open_calls", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, CallAssistantConfig.CALL_REPORT_NOTIFICATION_ID, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val summary = report.purpose
            ?: if (report.transcript.isNullOrBlank()) "AURA handled a call."
            else "Call transcript available."
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("AURA Call Assistant report")
            .setContentText("${report.callerName ?: report.phoneNumber ?: "Unknown caller"} — $summary")
            .setStyle(NotificationCompat.BigTextStyle().bigText(report.transcript.orEmpty().take(500)))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        report.audioPath?.let { path ->
            builder.addAction(
                android.R.drawable.ic_media_play,
                "Play recording",
                PendingIntent.getBroadcast(
                    this, 0, Intent(CA_ACTION_PLAY_RECORDING).putExtra("audio_path", path),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        manager.notify(CallAssistantConfig.CALL_REPORT_NOTIFICATION_ID, builder.build())
    }

    private fun serviceNotification(status: String): Notification {
        val manager = getSystemService(NotificationManager::class.java) ?: return Notification.Builder(this).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "AURA Call Assistant",
                    NotificationManager.IMPORTANCE_LOW).apply {
                    description = "AURA Call Assistant is active"
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
            )
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("aura_open_calls", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, CallAssistantService::class.java).setAction(CA_ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("AURA Call Assistant")
            .setContentText(status)
            .setContentIntent(contentIntent)
            .addAction(0, "Stop assistant", stopIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "AURA Call Assistant",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "AURA Call Assistant is active"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
        )
    }

    private fun runCasting(block: () -> Unit) {
        try { block() } catch (_: Exception) { Unit }
    }
}

/** Public entry points for starting/stopping the Call Assistant service. */
object CallAssistantServiceOps {
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context, Intent(context, CallAssistantService::class.java).setAction(CA_ACTION_START)
        )
    }

    fun startOutboundBooking(
        context: Context,
        phoneNumber: String,
        purpose: String,
        language: String,
        preferredDateTime: String?,
        recipientName: String?
    ) {
        val intent = Intent(context, CallAssistantService::class.java)
            .setAction(CA_ACTION_START_OUTBOUND_BOOKING)
            .putExtra(CA_EXTRA_PHONE, phoneNumber)
            .putExtra(CA_EXTRA_PURPOSE, purpose)
            .putExtra(CA_EXTRA_LANGUAGE, language)
            .putExtra(CA_EXTRA_DATE_TIME, preferredDateTime)
            .putExtra(CA_EXTRA_RECIPIENT, recipientName)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, CallAssistantService::class.java).setAction(CA_ACTION_STOP))
    }

    fun answerNow(context: Context) {
        context.startService(Intent(context, CallAssistantService::class.java).setAction(CA_ACTION_ANSWER_NOW))
    }

    fun takeOver(context: Context) {
        context.startService(Intent(context, CallAssistantService::class.java).setAction(CA_ACTION_TAKE_OVER))
    }

    fun endCall(context: Context) {
        context.startService(Intent(context, CallAssistantService::class.java).setAction(CA_ACTION_END_CALL))
    }

    fun isEnabled(settings: ButlerSettings): Boolean = settings.callAssistant.enabled
}
