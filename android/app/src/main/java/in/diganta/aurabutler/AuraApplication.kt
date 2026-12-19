package `in`.diganta.aurabutler

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import `in`.diganta.aurabutler.background.ReminderWorker
import `in`.diganta.aurabutler.background.AnalyzerDigestWorker
import `in`.diganta.aurabutler.analyzer.ProactiveAlertManager
import `in`.diganta.aurabutler.screen.ScreenCaptureService
import `in`.diganta.aurabutler.background.WakeWordService
import `in`.diganta.aurabutler.voice.AuraVoiceRuntime
import `in`.diganta.aurabutler.runtime.AdaptiveResourceGovernor
import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import `in`.diganta.aurabutler.runtime.LocalCrashJournal
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard
import `in`.diganta.aurabutler.voice.VoiceDiagnostics
import `in`.diganta.aurabutler.memory.EmbeddingModelFiles
import `in`.diganta.aurabutler.data.SecureStore

class AuraApplication : Application() {
    // Startup work that reads encrypted storage runs here, never on the main thread.
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        @Volatile var instance: AuraApplication? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        LocalCrashJournal.install(this)
        StudentBudgetGuard.initialize(this)
        AdaptiveResourceGovernor.initialize(this)
        AuraRuntimeStateMachine.startIfNeeded("application created")
        AuraVoiceRuntime.initialize(this)
        VoiceDiagnostics.recoverInterruptedNativeStage(this)
        ReminderWorker.createChannel(this)
        WakeWordService.createChannel(this)
        `in`.diganta.aurabutler.maintenance.ThermalWorkloadGuard.start(this)
        AnalyzerDigestWorker.createChannel(this)
        AnalyzerDigestWorker.schedule(this)
        ProactiveAlertManager.createChannel(this)
        ScreenCaptureService.createChannel(this)

        // The quantized MiniLM model is fetched only on unmetered Wi-Fi
        // while battery is not low; no model bytes are bundled into the APK.
        startupScope.launch {
            runCatching {
                if (SecureStore(this@AuraApplication).loadSettingsBlocking().semanticMemoryEnabled) {
                    EmbeddingModelFiles.enqueueIfMissing(this@AuraApplication)
                }
            }
        }
    }

    override fun onTerminate() {
        AdaptiveResourceGovernor.shutdown()
        instance = null
        super.onTerminate()
    }
}
