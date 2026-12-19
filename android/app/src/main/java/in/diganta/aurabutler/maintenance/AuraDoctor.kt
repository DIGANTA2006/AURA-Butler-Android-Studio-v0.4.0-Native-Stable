package `in`.diganta.aurabutler.maintenance

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.DeepResearchProvider
import `in`.diganta.aurabutler.voice.VoiceDiagnostics
import `in`.diganta.aurabutler.runtime.LocalCrashJournal
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard

object AuraDoctor {
    fun run(context: Context): String {
        val app = context.applicationContext
        val store = SecureStore(app)
        val settings = store.loadSettingsBlocking()
        val checks = mutableListOf<String>()

        // Safe automatic recovery: remove only abandoned AURA PDF staging files from
        // the app cache. User documents and Downloads are never touched.
        val staleTempsRemoved = repairStalePdfTemps(app)
        checks += if (staleTempsRemoved > 0) {
            "REPAIRED: Removed $staleTempsRemoved abandoned temporary PDF file(s) from AURA cache."
        } else {
            "INFO: No abandoned temporary PDF files needed cleanup."
        }

        checks += checkAssets(
            app,
            listOf(
                "voice/kws/encoder.int8.onnx",
                "voice/kws/decoder.int8.onnx",
                "voice/kws/joiner.int8.onnx",
                "voice/kws/tokens.txt",
                "voice/kws/aura_keywords.txt"
            ),
            "Wake-word model"
        )
        checks += checkAssets(
            app,
            listOf(
                "voice/whisper/encoder.int8.onnx",
                "voice/whisper/decoder.int8.onnx",
                "voice/whisper/tokens.txt"
            ),
            "Whisper model"
        )
        checks += checkAssets(
            app,
            listOf(
                "voice/piper/model.onnx",
                "voice/piper/tokens.txt",
                "voice/piper/espeak-ng-data/phondata",
                "voice/piper/espeak-ng-data/phontab"
            ),
            "Piper voice"
        )

        val microphoneGranted = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        checks += if (microphoneGranted) {
            "PASS: Microphone permission"
        } else {
            "FAIL: Microphone permission is missing"
        }

        val notificationAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            app.getSystemService(NotificationManager::class.java)
                .areNotificationsEnabled()
        }
        checks += if (notificationAllowed) {
            "PASS: Wake notification permission"
        } else {
            "FAIL: Notifications are blocked"
        }

        val powerManager = app.getSystemService(PowerManager::class.java)
        checks += if (powerManager.isIgnoringBatteryOptimizations(app.packageName)) {
            "PASS: Battery optimization exemption"
        } else {
            "WARN: Vivo may stop AURA; set battery use to Unrestricted"
        }

        val wake = VoiceDiagnostics.wakeStatus(app)
        checks += if (wake.active) {
            "PASS: Wake service active (${wake.status})"
        } else if (settings.wakeWordEnabled) {
            "FAIL: Wake is enabled in settings but the service is not active"
        } else {
            "INFO: Wake listening is disabled"
        }

        if (wake.source.isNotBlank()) {
            checks += "INFO: Wake microphone ${wake.source}, RMS ${"%.4f".format(wake.rms)}"
        }

        val crash = LocalCrashJournal.summary(app)
        checks += if (crash.isNullOrBlank()) {
            "PASS: No locally journaled uncaught crash"
        } else {
            "WARN: A previous uncaught crash was recorded locally."
        }
        if (!crash.isNullOrBlank()) {
            // LocalCrashJournal already redacts likely secrets; retain the actual
            // exception and first stack frames so the owner can identify the failure.
            checks += "LAST CRASH DETAIL (redacted): " +
                crash.replace(Regex("""\s+"""), " ").take(1_600)
        }

        val optionalAi = HybridAiProvider.configuredProviderLabel(settings)
        checks += if (optionalAi != "local-only") {
            "PASS: Optional AI route configured ($optionalAi)"
        } else {
            "INFO: Optional AI is disabled; local and keyless tools remain available"
        }
        checks += "INFO: ${StudentBudgetGuard.statusText()}"

        checks += if (settings.aiEnabled && settings.localAiEnabled && settings.localAiApiKey.isNotBlank()) {
            "PASS: OpenAI-compatible endpoint and token are configured"
        } else {
            "INFO: OpenAI-compatible is not fully enabled/configured"
        }

        checks += if (settings.privateVisionEnabled && settings.privateVisionEndpoint.isNotBlank() && settings.localAiApiKey.isNotBlank()) {
            "PASS: OpenAI-compatible vision screen vision is configured"
        } else {
            "INFO: OpenAI-compatible vision screen vision is not fully configured"
        }

        checks += if (DeepResearchProvider.isConfigured(settings)) {
            "PASS: Private deep research is configured (${DeepResearchProvider.normalizeMode(settings.researchMode)})"
        } else if (settings.researchEnabled) {
            "INFO: Deep research is enabled but the private Research Gateway/token is incomplete"
        } else {
            "INFO: Deep research is disabled"
        }

        checks += when (settings.speechLanguage.lowercase()) {
            "bn" -> "INFO: Preferred speech language is Bengali"
            "hi" -> "INFO: Preferred speech language is Hindi"
            "en" -> "INFO: Preferred speech language is English"
            else -> "INFO: Speech language is automatic (English/Bengali/Hindi)"
        }

        return buildString {
            appendLine("AURA doctor report")
            checks.forEach(::appendLine)
            append("State data is local. This report does not include microphone audio or API keys.")
        }
    }

    private fun repairStalePdfTemps(context: Context): Int {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1_000L
        return context.cacheDir.listFiles()
            .orEmpty()
            .filter { file ->
                file.isFile &&
                    file.name.startsWith("aura_pdf_") &&
                    file.name.endsWith(".pdf") &&
                    file.lastModified() < cutoff
            }
            .count { file -> runCatching { file.delete() }.getOrDefault(false) }
    }

    private fun checkAssets(
        context: Context,
        requiredPaths: List<String>,
        label: String
    ): String {
        val missing = requiredPaths.filterNot { path ->
            runCatching {
                context.assets.open(path).use { input -> input.read() >= 0 }
            }.getOrDefault(false)
        }
        return if (missing.isEmpty()) {
            "PASS: $label (${requiredPaths.size} required files present)"
        } else {
            "FAIL: $label is incomplete; missing ${missing.joinToString()}"
        }
    }

}
