package `in`.diganta.aurabutler.maintenance

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.background.WakeWordService
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.voice.VoiceDiagnostics

/**
 * Optional thermal guard for AURA-owned work only. It never kills other apps or
 * changes Android thermal policy. At SEVERE thermal status it pauses AURA's
 * wake-word foreground service; it restores it when the device cools if the
 * owner's wake-word setting is still enabled.
 */
object ThermalWorkloadGuard {
    private const val PREFS = "aura_maintenance_preferences"
    private const val KEY_ENABLED = "auto_thermal_pause_enabled"
    private const val KEY_PAUSED = "wake_word_paused_for_thermal"

    fun start(context: Context) {
        val app = context.applicationContext
        if (isEnabled(app) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Api29.start(app)
        }
    }

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Api29.stop()
            restoreWakeWordIfNeeded(app)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Api29.start(app)
            applyThermalStatus(app, Api29.currentStatus(app))
        }
    }

    fun isCurrentlyHot(context: Context): Boolean {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return Api29.currentStatus(context.applicationContext) >= PowerManager.THERMAL_STATUS_SEVERE
    }

    fun isWakeWordPausedByThermal(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PAUSED, false)

    private fun applyThermalStatus(context: Context, status: Int) {
        if (!isEnabled(context)) return
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) {
            pauseWakeWord(context)
        } else if (status <= PowerManager.THERMAL_STATUS_LIGHT) {
            restoreWakeWordIfNeeded(context)
        }
    }

    private fun pauseWakeWord(context: Context) {
        val settings = runCatching { SecureStore(context).loadSettingsBlocking() }.getOrNull() ?: return
        if (!settings.wakeWordEnabled) return
        // Remember the intended enabled state even when the app has not started
        // the listener yet. MainActivity will not start it while the phone is hot,
        // and this flag lets a later cool-state callback restore it.
        prefs(context).edit().putBoolean(KEY_PAUSED, true).apply()
        if (VoiceDiagnostics.wakeStatus(context).active) {
            runCatching { WakeWordService.setEnabled(context, false) }
        }
    }

    private fun restoreWakeWordIfNeeded(context: Context) {
        val wasPaused = prefs(context).getBoolean(KEY_PAUSED, false)
        if (!wasPaused) return
        val settings = runCatching { SecureStore(context).loadSettingsBlocking() }.getOrNull()
        val mayRestart = settings?.wakeWordEnabled == true &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED &&
            !isCurrentlyHot(context)
        prefs(context).edit().putBoolean(KEY_PAUSED, false).apply()
        if (mayRestart) {
            runCatching { WakeWordService.setEnabled(context, true) }
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @RequiresApi(Build.VERSION_CODES.Q)
    private object Api29 {
        @Volatile
        private var registered = false

        @Volatile
        private var powerManager: PowerManager? = null

        @Volatile
        private var listener: PowerManager.OnThermalStatusChangedListener? = null

        @Synchronized
        fun start(context: Context) {
            if (registered) return
            val power = context.getSystemService(PowerManager::class.java) ?: return
            val callback = PowerManager.OnThermalStatusChangedListener { status ->
                ThermalWorkloadGuard.applyThermalStatus(context, status)
            }
            runCatching {
                power.addThermalStatusListener(context.mainExecutor, callback)
                powerManager = power
                listener = callback
                registered = true
                ThermalWorkloadGuard.applyThermalStatus(context, power.currentThermalStatus)
            }
        }

        @Synchronized
        fun stop() {
            val power = powerManager
            val callback = listener
            if (power != null && callback != null) {
                runCatching { power.removeThermalStatusListener(callback) }
            }
            registered = false
            listener = null
            powerManager = null
        }

        fun currentStatus(context: Context): Int {
            val power = context.getSystemService(PowerManager::class.java)
                ?: return PowerManager.THERMAL_STATUS_NONE
            return power.currentThermalStatus
        }
    }
}