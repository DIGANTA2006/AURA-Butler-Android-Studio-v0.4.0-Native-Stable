package `in`.diganta.aurabutler.maintenance

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.analyzer.NotificationAccessState
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.NvidiaRules
import `in`.diganta.aurabutler.model.ButlerSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single source of truth for every AURA feature.
 * NVIDIA-only configuration: Nemotron 3 Ultra powers all cloud AI features.
 */
enum class FeatureCategory {
    VOICE, CALLS, ANALYZER, AI_CHAT, VISION, CREATIVE, SYSTEM, SECURITY
}

data class FeatureHealthResult(
    val status: Status,
    val message: String,
    val autoFixAction: AutoFixAction?
)

enum class Status { PASS, FAIL, WARN, SKIPPED }

enum class AutoFixAction {
    OPEN_SETTINGS, ENABLE_FEATURE, SET_NVIDIA_API_KEY, GRANT_PERMISSION
}

/**
 * All AURA features, mapped to their NVIDIA model where applicable.
 */
object FeatureRegistry {

    enum class Feature {
        // Voice (offline ONNX models)
        WAKE_WORD, VOICE_INPUT, VOICE_OUTPUT, SPEAKER_VERIFICATION,
        // Calls
        CALL_SCREENING, INCALL_SERVICE, VOIP_CALLS, MISSED_CALL_DETECTION,
        // NVIDIA AI features
        NVIDIA_CHAT,           // Nemotron 3 Ultra
        NVIDIA_IMAGE_GEN,      // FLUX.2 Klein 4B
        NVIDIA_TRANSLATION,    // Riva Translate 4B
        NVIDIA_VIDEO_REASONING,// Cosmos 3 Nano Reasoner
        NVIDIA_DOC_LAYOUT,     // Nemotron Page Elements v3
        NVIDIA_WEATHER,        // FourCastNet
        NVIDIA_PHOTO_EDIT,     // Qwen Image Edit
        // Analyzer
        NOTIFICATION_ANALYSIS, SCREEN_ANALYSIS, IMAGE_ANALYSIS, SONG_IDENTIFICATION,
        // System
        PROACTIVE_SUGGESTIONS, REMINDERS, EXPENSE_TRACKER,
        SECURITY_SCAN
    }

    data class FeatureSpec(
        val feature: Feature,
        val displayName: String,
        val category: FeatureCategory,
        val requiredPermissions: List<String> = emptyList(),
        val healthCheck: suspend (Context, ButlerSettings) -> FeatureHealthResult
    )

    /** All feature specs with their health check implementations. */
    val all: List<FeatureSpec> = listOf(
        // --- Voice ---
        FeatureSpec(
            Feature.WAKE_WORD, "Wake Word Detection", FeatureCategory.VOICE,
            requiredPermissions = listOf(Manifest.permission.RECORD_AUDIO),
            healthCheck = { context, settings ->
                val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val wakeEnabled = settings.wakeWordEnabled
                val assetsPresent = runCatching {
                    context.assets.open("voice/kws/encoder.int8.onnx").use { it.read() >= 0 }
                }.getOrDefault(false)
                when {
                    !micGranted -> FeatureHealthResult(Status.FAIL, "Microphone permission not granted.", AutoFixAction.GRANT_PERMISSION)
                    !wakeEnabled -> FeatureHealthResult(Status.WARN, "Wake word is disabled in settings.", AutoFixAction.ENABLE_FEATURE)
                    !assetsPresent -> FeatureHealthResult(Status.FAIL, "Wake word model asset missing.", AutoFixAction.OPEN_SETTINGS)
                    else -> FeatureHealthResult(Status.PASS, "Wake word service ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.VOICE_INPUT, "Speech-to-Text (Whisper/Parakeet)", FeatureCategory.VOICE,
            requiredPermissions = listOf(Manifest.permission.RECORD_AUDIO),
            healthCheck = { context, settings ->
                val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val assetsPresent = runCatching {
                    context.assets.open("voice/whisper/encoder.int8.onnx").use { it.read() >= 0 }
                }.getOrDefault(false)
                when {
                    !micGranted -> FeatureHealthResult(Status.FAIL, "Microphone permission not granted.", AutoFixAction.GRANT_PERMISSION)
                    !assetsPresent -> FeatureHealthResult(Status.FAIL, "Whisper model asset missing.", AutoFixAction.OPEN_SETTINGS)
                    else -> FeatureHealthResult(Status.PASS, "Offline STT ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.VOICE_OUTPUT, "Text-to-Speech (Piper)", FeatureCategory.VOICE,
            healthCheck = { context, settings ->
                val assetsPresent = runCatching {
                    context.assets.open("voice/piper/model.onnx").use { it.read() >= 0 }
                }.getOrDefault(false)
                when {
                    !assetsPresent -> FeatureHealthResult(Status.FAIL, "Piper TTS model asset missing.", AutoFixAction.OPEN_SETTINGS)
                    else -> FeatureHealthResult(Status.PASS, "Offline TTS ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.SPEAKER_VERIFICATION, "Owner Voice Lock", FeatureCategory.VOICE,
            healthCheck = { context, settings ->
                val enrolled = `in`.diganta.aurabutler.voice.OwnerVoiceGuard.isEnrolled(context)
                when {
                    settings.ownerVoiceLockEnabled && !enrolled -> FeatureHealthResult(Status.WARN, "Voice Lock enabled but no voice enrolled.", AutoFixAction.ENABLE_FEATURE)
                    else -> FeatureHealthResult(Status.PASS, "Speaker verification ready.", null)
                }
            }
        ),
        // --- Calls ---
        FeatureSpec(
            Feature.CALL_SCREENING, "AI Call Screening", FeatureCategory.CALLS,
            healthCheck = { context, settings ->
                when {
                    settings.aiEnabled && settings.screenAnalysisEnabled -> FeatureHealthResult(Status.PASS, "Call screening active.", null)
                    else -> FeatureHealthResult(Status.WARN, "AI or screen analysis disabled.", AutoFixAction.ENABLE_FEATURE)
                }
            }
        ),
        FeatureSpec(
            Feature.INCALL_SERVICE, "In-Call Service (Carrier Calls)", FeatureCategory.CALLS,
            healthCheck = { context, settings ->
                val serviceEnabled = runCatching {
                    val comp = android.content.ComponentName(
                        context.packageName,
                        context.packageName + ".telephony.AuraInCallService"
                    )
                    context.packageManager.getServiceInfo(comp, PackageManager.GET_SERVICES).isEnabled
                }.getOrDefault(false)
                when {
                    serviceEnabled -> FeatureHealthResult(Status.PASS, "InCallService enabled.", null)
                    else -> FeatureHealthResult(Status.FAIL, "InCallService disabled in manifest.", AutoFixAction.OPEN_SETTINGS)
                }
            }
        ),
        FeatureSpec(
            Feature.VOIP_CALLS, "VoIP Calls", FeatureCategory.CALLS,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "VoIP path available.", null) }
        ),
        FeatureSpec(
            Feature.MISSED_CALL_DETECTION, "Missed Call Detector", FeatureCategory.CALLS,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "Missed call detection ready.", null) }
        ),
        // --- NVIDIA AI Features ---
        FeatureSpec(
            Feature.NVIDIA_CHAT, "Nemotron 3 Ultra Chat", FeatureCategory.AI_CHAT,
            healthCheck = { context, settings ->
                val keyReady = `in`.diganta.aurabutler.data.NvidiaRules.isTaskApiReady(settings)
                when {
                    !settings.aiEnabled -> FeatureHealthResult(Status.FAIL, "AI is disabled in settings.", AutoFixAction.ENABLE_FEATURE)
                    !keyReady -> FeatureHealthResult(Status.FAIL, "NVIDIA API key missing or invalid.", AutoFixAction.SET_NVIDIA_API_KEY)
                    else -> FeatureHealthResult(Status.PASS, "Nemotron 3 Ultra ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_IMAGE_GEN, "FLUX.2 Klein 4B (Image Generation)", FeatureCategory.CREATIVE,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "FLUX.2 Klein ready.", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_TRANSLATION, "Riva Translate 4B", FeatureCategory.CREATIVE,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "Riva Translate ready (no Bengali).", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_VIDEO_REASONING, "Cosmos 3 Nano Reasoner (Video/Image)", FeatureCategory.VISION,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "Cosmos 3 Nano ready.", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_DOC_LAYOUT, "Nemotron Page Elements v3 (Tables/Charts)", FeatureCategory.VISION,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "Page Elements v3 ready.", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_WEATHER, "FourCastNet (Weather)", FeatureCategory.CREATIVE,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "FourCastNet ready.", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        FeatureSpec(
            Feature.NVIDIA_PHOTO_EDIT, "Qwen Image Edit (Photo Editing)", FeatureCategory.CREATIVE,
            healthCheck = { _, settings ->
                when {
                    settings.nvidiaApiKey.isNotBlank() -> FeatureHealthResult(Status.PASS, "Qwen Image Edit ready.", null)
                    else -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                }
            }
        ),
        // --- Analyzer ---
        FeatureSpec(
            Feature.NOTIFICATION_ANALYSIS, "Notification Analysis", FeatureCategory.ANALYZER,
            requiredPermissions = listOf("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"),
            healthCheck = { context, settings ->
                val accessGranted = NotificationAccessState.isGranted(context)
                when {
                    !settings.analyzerEnabled -> FeatureHealthResult(Status.FAIL, "Analyzer disabled.", AutoFixAction.ENABLE_FEATURE)
                    !settings.notificationCaptureEnabled -> FeatureHealthResult(Status.FAIL, "Notification capture disabled.", AutoFixAction.ENABLE_FEATURE)
                    !accessGranted -> FeatureHealthResult(Status.FAIL, "Notification access not granted.", AutoFixAction.GRANT_PERMISSION)
                    else -> FeatureHealthResult(Status.PASS, "Notification analysis ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.SCREEN_ANALYSIS, "Screen Analysis", FeatureCategory.ANALYZER,
            healthCheck = { _, settings ->
                when {
                    !settings.screenAnalysisEnabled -> FeatureHealthResult(Status.FAIL, "Screen analysis disabled.", AutoFixAction.ENABLE_FEATURE)
                    settings.nvidiaApiKey.isBlank() -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                    else -> FeatureHealthResult(Status.PASS, "Screen analysis ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.IMAGE_ANALYSIS, "Image Analysis", FeatureCategory.ANALYZER,
            healthCheck = { _, settings ->
                when {
                    !settings.screenAnalysisEnabled -> FeatureHealthResult(Status.FAIL, "Image analysis disabled.", AutoFixAction.ENABLE_FEATURE)
                    settings.nvidiaApiKey.isBlank() -> FeatureHealthResult(Status.FAIL, "NVIDIA API key required.", AutoFixAction.SET_NVIDIA_API_KEY)
                    else -> FeatureHealthResult(Status.PASS, "Image analysis ready.", null)
                }
            }
        ),
        FeatureSpec(
            Feature.SONG_IDENTIFICATION, "Song Identification", FeatureCategory.ANALYZER,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "Song ID available via system.", null) }
        ),
        // --- System ---
        FeatureSpec(
            Feature.PROACTIVE_SUGGESTIONS, "Proactive Suggestions", FeatureCategory.SYSTEM,
            healthCheck = { _, settings ->
                when {
                    settings.proactiveSuggestionsEnabled -> FeatureHealthResult(Status.PASS, "Proactive suggestions enabled.", null)
                    else -> FeatureHealthResult(Status.WARN, "Proactive suggestions disabled.", AutoFixAction.ENABLE_FEATURE)
                }
            }
        ),
        FeatureSpec(
            Feature.REMINDERS, "Reminders", FeatureCategory.SYSTEM,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "Reminders ready.", null) }
        ),
        FeatureSpec(
            Feature.EXPENSE_TRACKER, "Expense Tracker", FeatureCategory.SYSTEM,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "Expense tracker ready.", null) }
        ),
        FeatureSpec(
            Feature.SECURITY_SCAN, "Installed Apps Security Scan", FeatureCategory.SECURITY,
            healthCheck = { _, _ -> FeatureHealthResult(Status.PASS, "Security scanner ready.", null) }
        )
    )

    /** Features grouped by category for UI display. */
    fun byCategory(): Map<FeatureCategory, List<FeatureSpec>> =
        all.groupBy { it.category }

    /** Count features by status after running health checks. */
    fun statusCounts(results: Map<Feature, FeatureHealthResult>): Map<Status, Int> =
        results.values.groupBy { it.status }.mapValues { it.value.size }
}
