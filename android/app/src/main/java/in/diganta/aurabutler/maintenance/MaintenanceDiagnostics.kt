package `in`.diganta.aurabutler.maintenance

import android.Manifest
import android.app.role.RoleManager
import android.net.Uri
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.StatFs
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.analyzer.NotificationAccessState
import `in`.diganta.aurabutler.analyzer.NotificationVault
import `in`.diganta.aurabutler.data.GeminiAiProvider
import `in`.diganta.aurabutler.data.GeminiCommandInterpreter
import `in`.diganta.aurabutler.data.GeminiAnalyzerProvider
import `in`.diganta.aurabutler.data.GroqAiProvider
import `in`.diganta.aurabutler.data.GroqVisionClient
import `in`.diganta.aurabutler.data.DeepResearchProvider
import `in`.diganta.aurabutler.data.PrivateDocumentProvider
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.NvidiaAiProvider
import `in`.diganta.aurabutler.data.NvidiaRules
import `in`.diganta.aurabutler.data.NvidiaVisionClient
import `in`.diganta.aurabutler.data.OpenAiCompatibleProvider
import `in`.diganta.aurabutler.data.PrivateVisionProvider
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.data.EncryptedPrefsRecovery
import `in`.diganta.aurabutler.data.NvidiaTranslationProvider
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.device.DeviceHealthManager
import `in`.diganta.aurabutler.document.DocumentInputReader
import `in`.diganta.aurabutler.files.FileTools
import `in`.diganta.aurabutler.image.ImageGenerator
import `in`.diganta.aurabutler.image.ImageRequest
import `in`.diganta.aurabutler.image.NvidiaCosmosVideoClient
import `in`.diganta.aurabutler.data.NemotronPageElementsClient
import `in`.diganta.aurabutler.image.ImageEditRequest
import `in`.diganta.aurabutler.image.ImageEditProvider
import `in`.diganta.aurabutler.image.ImageSettings
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.runtime.OperatingMode
import `in`.diganta.aurabutler.runtime.SecretRedactor
import `in`.diganta.aurabutler.voice.VoiceDiagnostics
import `in`.diganta.aurabutler.voice.AuraVoiceRuntime
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Device-side checks plus explicit, quota-consuming provider smoke tests. */
object MaintenanceDiagnostics {
    suspend fun runDeviceChecks(context: Context): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val lines = mutableListOf<String>()
        lines += "AURA DEVICE DIAGNOSTICS"
        lines += "Time: ${java.time.Instant.now()}"
        lines += "App: ${app.packageName}"
        lines += "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        lines += ""
        EncryptedPrefsRecovery.currentWarnings().forEach { warning ->
            lines += "WARN | Encrypted preference recovery | ${safeError(IOException(warning))}"
        }

        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val network = connectivity?.activeNetwork
        val caps = network?.let { active -> connectivity?.getNetworkCapabilities(active) }
        val internet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        lines += when {
            validated -> "PASS | Network | Android reports a validated internet connection. This does not prove every API host is reachable."
            internet -> "WARN | Network | Network has internet capability but Android has not validated it."
            else -> "WARN | Network | No validated internet connection is currently available."
        }

        val micGranted = ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val wakeBeforeMicrophoneProbe = VoiceDiagnostics.wakeStatus(app)
        lines += if (micGranted) "PASS | Microphone permission | Granted." else "SKIPPED | Microphone test | RECORD_AUDIO permission is not granted."
        if (micGranted && wakeBeforeMicrophoneProbe.active) {
            lines += "SKIPPED | Microphone hardware probe | AURA wake-word service is already using the microphone; stopping it just for diagnostics would interrupt your setup."
        } else if (micGranted) {
            lines += microphoneProbe(app)
        }
        val notificationAccess = NotificationAccessState.isGranted(app)
        lines += if (notificationAccess) "PASS | Notification access | AURA's notification listener is enabled." else "WARN | Notification access | Enable AURA in Android Notification Access settings for notification/link monitoring."
        lines += if (LinkSafetyMonitor.isEnabled(app)) "PASS | Link monitor | Local notification-link inspection is enabled." else "INFO | Link monitor | Disabled. Enable it below to inspect URLs exposed in notifications."
        lines += if (ThermalWorkloadGuard.isEnabled(app)) "PASS | Thermal guard | AURA wake-word workload can be paused at severe thermal status." else "INFO | Thermal guard | Automatic AURA workload pause is disabled."
        lines += "INFO | Device health | ${DeviceHealthManager(app).report()}"
        lines += "INFO | AURA cache | ${CacheCleaner.formatBytes(CacheCleaner.cacheBytes(app))} is currently disposable by AURA's cache cleaner."

        val storage = runCatching {
            val stats = StatFs(app.filesDir.absolutePath)
            stats.availableBytes
        }.getOrNull()
        lines += if (storage != null) "PASS | App storage | ${formatBytes(storage)} available to AURA's app storage." else "WARN | App storage | Available storage could not be read."

        val wake = VoiceDiagnostics.wakeStatus(app)
        lines += when {
            wake.active -> "PASS | Wake word | Service is active (${wake.status})."
            runCatching { SecureStore(app).loadSettingsBlocking().wakeWordEnabled }.getOrDefault(false) -> "WARN | Wake word | Enabled in settings, but the foreground service is not active."
            else -> "INFO | Wake word | Disabled in settings."
        }

        val settings = runCatching { SecureStore(app).loadSettingsBlocking() }.getOrNull()
        if (settings == null) {
            lines += "FAIL | Secure settings | AURA could not load encrypted settings."
        } else {
            lines += "PASS | Secure settings | Encrypted settings opened successfully."
            lines += "INFO | Chat providers | ${HybridAiProvider.configuredProviderLabel(settings)} (configuration only; use the live test button to verify API responses)."
            lines += providerConfigurationLines(settings)
            lines += if (settings.researchEnabled && settings.researchEndpoint.isNotBlank()) "INFO | Research | Endpoint is configured; live research is not called during this local check." else "SKIPPED | Research | Disabled or endpoint not configured."
            lines += if (settings.semanticMemoryEnabled) "INFO | Memory | Semantic memory is enabled in settings; database retrieval requires a separate interactive check." else "INFO | Memory | Semantic memory is disabled."
            lines += if (settings.proactiveSuggestionsEnabled) "INFO | Proactive engine | Proactive suggestions are enabled in settings." else "INFO | Proactive engine | Proactive suggestions are disabled."
        }

        lines += ""
        lines += "AURA DOCTOR / MODEL ASSETS"
        runCatching { AuraDoctor.run(app) }
            .onSuccess { lines += it.lines().drop(1) }
            .onFailure { lines += "FAIL | AuraDoctor | ${safeError(it)}" }

        lines += ""
        lines += "PHONE / CALL CAPABILITY"
        val isDefaultDialer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true }.getOrDefault(false)
        } else {
            runCatching { app.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage == app.packageName }.getOrDefault(false)
        }
        lines += if (isDefaultDialer) {
            "INFO | Cellular calls | AURA currently holds the default dialer role."
        } else {
            "INFO | Cellular calls | AURA is not the default dialer (as requested). Android does not let a normal non-default app answer SIM calls or inject AI speech into them."
        }
        lines += "INFO | Call automation | A 27–29 second auto-answer-and-talk workflow for ordinary carrier calls is not available without the default-dialer role and carrier/platform support. AURA's configured VoIP path is separate."

        lines += ""
        lines += "PDF / FILE TOOL SELF-TEST"
        lines += pdfRendererProbe(app)
        lines += pdfToImagePipelineProbe(app)
        lines += "INFO | PDF to JPG/PNG | File Tools exports completed images to Downloads/Butler. Diagnostic output files are removed after the temporary conversion test."
        lines += "INFO | Image Studio | A real small image-generation smoke test runs in the Specialist/Media checks below when you choose Run all diagnostics."

        lines += ""
        lines += "INSTALLED-APP SECURITY REVIEW"
        runCatching { DeviceSecurityAudit.scan(app) }
            .onSuccess { report ->
                lines += "INFO | App metadata review | ${report.appsScanned} user-installed app(s) reviewed; ${report.findings.size} app(s) have sideload/risky-permission indicators. These are review flags, not malware detections."
                report.findings.take(12).forEach { finding ->
                    lines += "WARN | Review app | ${finding.appName} (${finding.packageName}): ${finding.summary}"
                }
                if (report.accessibilityServices.isNotEmpty()) lines += "INFO | Accessibility services | ${report.accessibilityServices.joinToString().take(500)}"
                if (report.notificationListeners.isNotEmpty()) lines += "INFO | Notification listeners | ${report.notificationListeners.joinToString().take(500)}"
            }
            .onFailure { lines += "WARN | App metadata review | ${safeError(it)}" }

        lines += ""
        lines += "RECENT NOTIFICATION LINK REVIEW"
        if (notificationAccess) {
            runCatching {
                val recent = NotificationVault(app).list(limit = 120)
                var inspected = 0
                var risky = 0
                recent.forEach { item ->
                    val text = listOf(item.title, item.text, item.subText).joinToString(" ")
                    val matcher = URL_PATTERN.findAll(text).take(4)
                    matcher.forEach { match ->
                        inspected++
                        val verdict = LinkSafetyChecker.check(match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']'))
                        if (verdict.level == LinkSafetyChecker.Level.HIGH_RISK || verdict.level == LinkSafetyChecker.Level.CAUTION) {
                            risky++
                            lines += "WARN | Notification URL | ${item.appName}: ${verdict.host} — ${verdict.reasons.firstOrNull().orEmpty()}"
                        }
                    }
                }
                lines += "INFO | Notification URL review | Inspected $inspected visible URL(s) in AURA's locally captured notification history; $risky showed heuristic warning signs."
            }.onFailure { lines += "WARN | Notification URL review | ${safeError(it)}" }
        } else {
            lines += "SKIPPED | Notification URL review | Android Notification Access is not enabled."
        }

        lines += ""
        lines += "SECURITY LIMITATIONS"
        lines += "INFO | Antivirus | AURA's app-metadata and file heuristics are not a signature-based antivirus. Use Google Play Protect for installed-app malware scanning."
        lines += "INFO | Scope | Android does not let AURA silently read/delete WhatsApp's private message database, inspect every other app's files, or clear other apps' private caches."
        lines += "INFO | Link protection | Link warnings inspect text exposed in notifications when Notification Access is granted; they do not remove messages or prove a URL safe."
        lines += "INFO | Thermal | Android controls hardware cooling. AURA can only pause its own wake-word workload when the optional thermal guard is enabled."
        lines += ""
        lines += "OVERALL | Device checks, provider chat/vision tests, specialist endpoints, and file/media self-tests are included in this full run when configured. Some acoustic accuracy, cellular-call and action workflows still require manual on-device tests."
        lines.joinToString("\n")
    }

    suspend fun testChatProviders(context: Context): String = withContext(Dispatchers.IO) {
        val settings = SecureStore(context.applicationContext).loadSettingsBlocking()
        if (!settings.aiEnabled || settings.operatingMode == OperatingMode.DEVICE_ONLY) {
            return@withContext "CHAT CONNECTION TESTS\nSKIPPED | AI is disabled or Device-only mode is active. No network request was sent."
        }
        val conversation = ConversationContext.empty(settings)
        val prompt = "This is an AURA connection diagnostic. Reply with the exact text AURA_DIAGNOSTIC_OK and nothing else."
        val results = mutableListOf("CHAT CONNECTION TESTS", "Synthetic prompt only. No chat history or personal memory is included.")

        suspend fun test(name: String, call: suspend () -> String?) {
            val start = System.currentTimeMillis()
            try {
                val answer = withTimeout(55_000L) { call() }
                val elapsed = System.currentTimeMillis() - start
                if (answer.isNullOrBlank()) {
                    results += "FAIL | $name | Empty response (${elapsed}ms)."
                } else {
                    val marker = if (answer.contains("AURA_DIAGNOSTIC_OK", ignoreCase = true)) "expected marker received" else "response received; expected marker not exact"
                    results += "PASS | $name | $marker (${elapsed}ms)."
                }
            } catch (timeout: TimeoutCancellationException) {
                results += "FAIL | $name | Timed out after ${System.currentTimeMillis() - start}ms."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                results += "FAIL | $name | ${safeError(error)}"
            }
        }

        if (settings.localAiEnabled && settings.localAiApiKey.isNotBlank()) {
            test("OpenAI-compatible chat") { OpenAiCompatibleProvider().answer(prompt, conversation) }
        } else results += "SKIPPED | OpenAI-compatible chat | Endpoint/token not configured."

        if (settings.geminiApiKey.isNotBlank() && HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GEMINI)) {
            test("Gemini chat") { GeminiAiProvider().answer(prompt, conversation) }
        } else results += "SKIPPED | Gemini chat | Not configured or public-provider consent is off."

        if (settings.groqApiKey.isNotBlank() && HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GROQ)) {
            test("Groq chat") { GroqAiProvider().answer(prompt, conversation) }
        } else results += "SKIPPED | Groq chat | Not configured or public-provider consent is off."

        val modelRoutingStore = ModelRoutingKeyStore(context.applicationContext)
        if (NvidiaAiProvider.isChatReady(modelRoutingStore, settings)) {
            test("NVIDIA Nemotron chat") { NvidiaAiProvider(modelRoutingStore).answer(prompt, conversation) }
        } else results += "SKIPPED | NVIDIA chat | No Nemotron or NVIDIA master key is configured, Nemotron is not selected, cloud AI is disabled, or Device-only mode is active."

        results.joinToString("\n")
    }

    suspend fun testSpecialistFeatures(context: Context): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val settings = SecureStore(app).loadSettingsBlocking()
        val results = mutableListOf(
            "SPECIALIST AI / DOCUMENT / MEDIA TESTS",
            "Only synthetic test text/document/image data is used. No personal messages, files or photos are uploaded."
        )

        suspend fun test(name: String, timeoutMs: Long = 100_000L, call: suspend () -> String) {
            val start = System.currentTimeMillis()
            try {
                val answer = withTimeout(timeoutMs) { call() }
                val elapsed = System.currentTimeMillis() - start
                if (answer.isBlank()) results += "FAIL | $name | Empty result (${elapsed}ms)."
                else results += "PASS | $name | Response received (${elapsed}ms)."
            } catch (timeout: TimeoutCancellationException) {
                results += "FAIL | $name | Timed out after ${System.currentTimeMillis() - start}ms."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                results += "FAIL | $name | ${safeError(error)}"
            }
        }

        if (VoiceDiagnostics.wakeStatus(app).active) {
            results += "SKIPPED | Offline Whisper inference | Wake-word service is active and may hold the KWS native model. Stop wake listening manually, then rerun diagnostics to avoid interrupting live voice service."
        } else {
            test("Offline Whisper inference / model load", 100_000L) {
                AuraVoiceRuntime.initialize(app)
                AuraVoiceRuntime.transcribe(FloatArray(16_000), "en")
                "Whisper completed a one-second synthetic silence inference. This verifies model/runtime execution, not speech-recognition accuracy."
            }
        }

        val routingKeys = ModelRoutingKeyStore(app)
        val rivaKey = ModelRoutingKeyStore.resolveKey(routingKeys.rivaTranslateApiKey, settings.nvidiaApiKey)
        if (settings.aiEnabled && settings.operatingMode != OperatingMode.DEVICE_ONLY && rivaKey.isNotBlank()) {
            test("NVIDIA Riva Translate 4B (English to Hindi)", 90_000L) {
                NvidiaTranslationProvider().translateIfRequested(
                    message = "Translate from English to Hindi: Good morning. This is an AURA connection test.",
                    context = ConversationContext.empty(settings),
                    apiKeyOverride = rivaKey
                ) ?: throw IOException("Riva did not return a translation for the supported English-to-Hindi test.")
            }
        } else {
            results += "SKIPPED | NVIDIA Riva Translate | No Riva/main NVIDIA key, cloud AI is disabled, or Device-only mode is active. Bengali is not a supported Riva language."
        }

        if (DeepResearchProvider.isConfigured(settings)) {
            test("Private research gateway", 150_000L) {
                val result = DeepResearchProvider().research(
                    query = "AURA synthetic connection test: briefly explain what an Android APK is.",
                    settings = settings,
                    requestedMode = "quick"
                )
                result.answer.ifBlank { throw IOException("Research returned an empty answer.") }
            }
        } else {
            results += "SKIPPED | Private research gateway | Research is disabled or its private endpoint/token is not configured."
        }

        if (settings.aiEnabled && settings.localAiEnabled && settings.localAiApiKey.isNotBlank()) {
            test("OpenAI-compatible document endpoint", 100_000L) {
                val document = DocumentInputReader.PreparedDocument(
                    displayName = "AURA_Diagnostics_Synthetic.txt",
                    mimeType = "text/plain",
                    bytes = "AURA synthetic document test. Reference code: BUTLER-HEALTH-OK.".toByteArray(Charsets.UTF_8)
                )
                val response = PrivateDocumentProvider().analyze(
                    document = document,
                    prompt = "Return the reference code in this synthetic test document.",
                    settings = settings
                )
                response.answer
            }
        } else {
            results += "SKIPPED | OpenAI-compatible document endpoint | OpenAI-compatible is not fully enabled/configured."
        }

        if (
            settings.analyzerEnabled && settings.cloudAnalyzerSummaries &&
            settings.geminiApiKey.isNotBlank() &&
            HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GEMINI)
        ) {
            test("Gemini notification analyzer", 70_000L) {
                GeminiAnalyzerProvider().analyzeNotifications(
                    items = listOf(
                        GeminiAnalyzerProvider.NotificationItem(
                            appName = "AURA synthetic diagnostic",
                            content = "Synthetic reminder: review the AURA health check report. No action is required."
                        )
                    ),
                    settings = settings,
                    channelLabel = "AURA synthetic diagnostic"
                )
            }
        } else {
            results += "SKIPPED | Gemini notification analyzer | Analyzer/cloud summary is disabled, key is missing, or Gemini consent is off."
        }

        if (
            settings.aiEnabled && settings.aiCommandRepairEnabled && settings.smartCommandCorrection &&
            settings.geminiApiKey.isNotBlank() &&
            HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GEMINI)
        ) {
            test("Gemini command correction", 45_000L) {
                GeminiCommandInterpreter().repairCommand("open settngs", settings)
                    ?.correctedCommand
                    ?.takeIf(String::isNotBlank)
                    ?: throw IOException("The command correction endpoint returned no corrected command. No action was executed.")
            }
        } else {
            results += "SKIPPED | Gemini command correction | Feature is disabled, Gemini is not configured, or public-provider consent is off."
        }

        if (settings.aiEnabled && settings.operatingMode != OperatingMode.DEVICE_ONLY) {
            test("Image Studio generation", 180_000L) {
                val imageSettings = ImageSettings(app)
                val secureSettings = SecureStore(app).loadSettingsBlocking()
                val generated = ImageGenerator.generate(
                    context = app,
                    settings = imageSettings,
                    nvidiaKey = ModelRoutingKeyStore.resolveKey(routingKeys.fluxApiKey, secureSettings.nvidiaApiKey),
                    request = ImageRequest(
                        prompt = "A clean minimal flat illustration of a blue square with large readable white text AURA TEST, plain light background, no extra words.",
                        width = 1024,
                        height = 1024,
                        steps = 6,
                        seed = 20261201L
                    ),
                    choice = imageSettings.provider
                )
                if (generated.bytes.isEmpty()) throw IOException("Image Studio returned an empty image.")
                "${generated.providerLabel}; saved to ${generated.savedTo}; ${generated.bytes.size} bytes"
            }
        } else {
            results += "SKIPPED | Image Studio generation | Cloud AI is disabled or Device-only mode is active."
        }

        val imageSettings = ImageSettings(app)
        if (settings.aiEnabled && settings.operatingMode != OperatingMode.DEVICE_ONLY && routingKeys.qwenEditApiKey.isNotBlank()) {
            test("Qwen Image Edit (synthetic photo)", 240_000L) {
                val source = createSyntheticVisionImage()
                val edited = ImageGenerator.edit(
                    context = app,
                    settings = imageSettings,
                    geminiKey = "",
                    routingKeys = routingKeys,
                    request = ImageEditRequest(
                        prompt = "Keep the composition and replace the blue background with pale green. Preserve the text AURA TEST clearly.",
                        sourceBytes = source,
                        sourceMime = "image/png",
                        width = 640,
                        height = 480
                    ),
                    choice = ImageEditProvider.QWEN
                )
                "${edited.providerLabel}; saved to ${edited.savedTo}; ${edited.bytes.size} bytes"
            }
        } else {
            results += "SKIPPED | Qwen Image Edit | No DashScope/self-hosted Qwen key, cloud AI disabled, or Device-only mode active. NVIDIA key alone does not authenticate this endpoint."
        }

        val pageKey = ModelRoutingKeyStore.resolveKey(routingKeys.pageElementsApiKey, settings.nvidiaApiKey)
        if (settings.aiEnabled && settings.operatingMode != OperatingMode.DEVICE_ONLY && pageKey.isNotBlank()) {
            test("Nemotron Page Elements v3 (synthetic document)", 120_000L) {
                val layout = NemotronPageElementsClient.detect(
                    nvidiaKey = pageKey,
                    imageBytes = createSyntheticDocumentPage(),
                    mimeType = "image/png",
                    endpoint = routingKeys.pageElementsEndpoint
                )
                layout.summary
            }
        } else {
            results += "SKIPPED | Nemotron Page Elements v3 | No model-specific or main NVIDIA key, cloud AI disabled, or Device-only mode active."
        }

        val cosmosKey = ModelRoutingKeyStore.resolveKey(routingKeys.cosmosApiKey, settings.nvidiaApiKey)
        if (settings.aiEnabled && settings.operatingMode != OperatingMode.DEVICE_ONLY && cosmosKey.isNotBlank()) {
            test("Cosmos3 Nano text-to-video", 360_000L) {
                NvidiaCosmosVideoClient.generateAndSave(
                    context = app,
                    apiKey = cosmosKey,
                    prompt = "A short clean animation of a small blue geometric assistant icon appearing on a white desk. No text, logos, people or sensitive content."
                )
            }
        } else {
            results += "SKIPPED | Cosmos3 Nano video generation | No Cosmos-specific or main NVIDIA key, cloud AI disabled, or Device-only mode active."
        }

        results.joinToString("\n")
    }

    suspend fun testVisionProviders(context: Context): String = withContext(Dispatchers.IO) {
        val settings = SecureStore(context.applicationContext).loadSettingsBlocking()
        if (!settings.aiEnabled || settings.operatingMode == OperatingMode.DEVICE_ONLY) {
            return@withContext "VISION CONNECTION TESTS\nSKIPPED | Cloud AI is disabled or Device-only mode is active. No image was sent."
        }
        val bytes = createSyntheticVisionImage()
        val results = mutableListOf(
            "VISION CONNECTION TESTS",
            "A synthetic colour-and-label image is used. No personal screenshot or photo is sent."
        )

        suspend fun test(name: String, call: suspend () -> String) {
            val start = System.currentTimeMillis()
            try {
                val answer = withTimeout(70_000L) { call() }
                val elapsed = System.currentTimeMillis() - start
                if (answer.isBlank()) results += "FAIL | $name | Empty response (${elapsed}ms)."
                else results += "PASS | $name | Image response received (${elapsed}ms)."
            } catch (timeout: TimeoutCancellationException) {
                results += "FAIL | $name | Timed out after ${System.currentTimeMillis() - start}ms."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                results += "FAIL | $name | ${safeError(error)}"
            }
        }

        if (settings.privateVisionEnabled && settings.localAiApiKey.isNotBlank()) {
            test("OpenAI-compatible vision vision") {
                PrivateVisionProvider().analyzeImage(
                    imageBytes = bytes,
                    mimeType = "image/png",
                    prompt = "Read the short label in this synthetic test image and describe its background colour.",
                    settings = settings.copy(nvidiaApiKey = "")
                )
            }
        } else results += "SKIPPED | OpenAI-compatible vision vision | Private endpoint/token is not configured."

        if (NvidiaRules.isTaskApiReady(settings)) {
            val modelRoutingStore = ModelRoutingKeyStore(context.applicationContext)
            test("NVIDIA vision") {
                NvidiaVisionClient.analyze(
                    bytes,
                    "image/png",
                    "Read the short label in this synthetic test image and describe its background colour.",
                    settings,
                    modelRoutingStore
                )
            }
        } else results += "SKIPPED | NVIDIA vision | NVIDIA key or cloud permission is unavailable."

        if (settings.groqApiKey.isNotBlank() && HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GROQ)) {
            test("Groq vision") {
                GroqVisionClient.analyze(
                    bytes,
                    "image/png",
                    "Read the short label in this synthetic test image and describe its background colour.",
                    settings
                )
            }
        } else results += "SKIPPED | Groq vision | Not configured or public-provider consent is off."

        if (
            GeminiAnalyzerProvider().isScreenAnalysisConfigured(settings) &&
            HybridAiProvider.publicProviderAllowed(settings, HybridAiProvider.PROVIDER_GEMINI)
        ) {
            test("Gemini vision") {
                GeminiAnalyzerProvider().analyzeScreen(
                    imageBytes = bytes,
                    mimeType = "image/png",
                    prompt = "Read the short label in this synthetic test image and describe its background colour.",
                    settings = settings
                )
            }
        } else results += "SKIPPED | Gemini vision | Not configured or public-provider consent is off."

        results.joinToString("\n")
    }

    private fun microphoneProbe(context: Context): String {
        // Explicit permission check to satisfy lint and handle revoked permissions at runtime
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return "SKIPPED | Microphone hardware | RECORD_AUDIO permission is not granted."
        }

        val sampleRate = 16_000
        val minimum = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimum <= 0) return "FAIL | Microphone hardware | AudioRecord returned buffer error $minimum."
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, sampleRate / 2)
            )
        }.getOrElse { return "FAIL | Microphone hardware | ${safeError(it)}" }
        return try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                "FAIL | Microphone hardware | AudioRecord did not initialize."
            } else {
                recorder.startRecording()
                val buffer = ShortArray(1_600)
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) "PASS | Microphone hardware | Captured $read temporary samples; audio was not saved or uploaded."
                else "FAIL | Microphone hardware | AudioRecord read returned $read."
            }
        } catch (error: SecurityException) {
            "FAIL | Microphone hardware | Permission was denied: ${safeError(error)}"
        } catch (error: Exception) {
            "FAIL | Microphone hardware | ${safeError(error)}"
        } finally {
            runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
            recorder.release()
        }
    }

    private fun pdfRendererProbe(context: Context): String {
        val file = runCatching { File.createTempFile("aura_pdf_probe_", ".pdf", context.cacheDir) }
            .getOrElse { return "FAIL | PDF renderer | Could not create a temporary self-test PDF: ${safeError(it)}" }
        return try {
            val document = PdfDocument()
            try {
                val info = PdfDocument.PageInfo.Builder(160, 100, 1).create()
                val page = document.startPage(info)
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawText("AURA PDF TEST", 12f, 50f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 14f })
                document.finishPage(page)
                FileOutputStream(file).use { output -> document.writeTo(output) }
            } finally {
                document.close()
            }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount != 1) throw IOException("PDF renderer returned ${renderer.pageCount} pages.")
                    renderer.openPage(0).use { pdfPage ->
                        val bitmap = Bitmap.createBitmap(pdfPage.width, pdfPage.height, Bitmap.Config.ARGB_8888)
                        try {
                            pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            "PASS | PDF renderer | Generated and rendered a one-page PDF successfully."
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } catch (error: Exception) {
            "FAIL | PDF renderer | ${safeError(error)}"
        } finally {
            runCatching { file.delete() }
        }
    }

    private fun pdfToImagePipelineProbe(context: Context): String {
        val pdfFile = runCatching {
            File.createTempFile("aura_pdf_conversion_probe_", ".pdf", context.cacheDir)
        }.getOrElse { return "FAIL | PDF to JPG/PNG | Could not create a temporary test PDF: ${safeError(it)}" }
        val generatedOutputNames = mutableListOf<String>()
        try {
            val document = PdfDocument()
            try {
                val info = PdfDocument.PageInfo.Builder(180, 120, 1).create()
                val page = document.startPage(info)
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawText("AURA PDF CONVERSION TEST", 10f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 12f
                })
                document.finishPage(page)
                FileOutputStream(pdfFile).use { output -> document.writeTo(output) }
            } finally {
                document.close()
            }

            val uri = Uri.fromFile(pdfFile)
            val jpeg = FileTools.run(context, FileTools.Request.PdfToImages(listOf(uri), png = false))
            generatedOutputNames += jpeg.outputs.map { it.name }
            if (jpeg.outputs.isEmpty() || jpeg.problems.isNotEmpty()) {
                throw IOException(jpeg.problems.joinToString("; ").ifBlank { "PDF-to-JPEG produced no output." })
            }
            val png = FileTools.run(context, FileTools.Request.PdfToImages(listOf(uri), png = true))
            generatedOutputNames += png.outputs.map { it.name }
            if (png.outputs.isEmpty() || png.problems.isNotEmpty()) {
                throw IOException(png.problems.joinToString("; ").ifBlank { "PDF-to-PNG produced no output." })
            }
            return "PASS | PDF to JPG/PNG | Both JPEG and PNG conversion paths completed. Temporary outputs will be removed."
        } catch (error: Exception) {
            return "FAIL | PDF to JPG/PNG | ${safeError(error)}"
        } finally {
            generatedOutputNames.forEach { name ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        context.contentResolver.delete(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                            arrayOf(name, "%/Butler/%")
                        )
                    } else {
                        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        File(File(root, "Butler"), name).delete()
                    }
                }
            }
            runCatching { pdfFile.delete() }
        }
    }

    private fun createSyntheticDocumentPage(): ByteArray {
        val bitmap = Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f; isFakeBoldText = true }
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 25f }
            val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; strokeWidth = 2f }
            canvas.drawText("AURA TEST DOCUMENT", 48f, 92f, title)
            canvas.drawText("Synthetic page for connection diagnostics", 48f, 148f, body)
            canvas.drawText("Section 1: Endpoint verification", 48f, 230f, body)
            for (y in 300..760 step 56) canvas.drawLine(48f, y.toFloat(), 672f, y.toFloat(), rule)
            canvas.drawText("Reference: AURA-DIAGNOSTIC-OK", 48f, 850f, body)
            val output = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            return output.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun createSyntheticVisionImage(): ByteArray {
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(28, 84, 150))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 26f
                isFakeBoldText = true
            }
            canvas.drawText("AURA TEST", 28f, 96f, paint)
            val output = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            return output.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun providerConfigurationLines(settings: `in`.diganta.aurabutler.model.ButlerSettings): List<String> = buildList {
        add(if (settings.localAiEnabled && settings.localAiApiKey.isNotBlank()) "INFO | OpenAI-compatible | Enabled/configured; live test is separate." else "SKIPPED | OpenAI-compatible | Not fully configured.")
        add(if (settings.geminiApiKey.isNotBlank()) "INFO | Gemini | API key configured; privacy consent and live connectivity are checked separately." else "SKIPPED | Gemini | API key is blank.")
        add(if (settings.groqApiKey.isNotBlank()) "INFO | Groq | API key configured; privacy consent and live connectivity are checked separately." else "SKIPPED | Groq | API key is blank.")
        add(if (settings.nvidiaApiKey.isNotBlank()) "INFO | NVIDIA | API key configured; model availability is checked by the live test." else "SKIPPED | NVIDIA | API key is blank.")
        add(if (settings.privateVisionEnabled && settings.localAiApiKey.isNotBlank()) "INFO | OpenAI-compatible vision vision | Enabled/configured." else "SKIPPED | OpenAI-compatible vision vision | Not fully configured.")
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> "%.2f GB".format(Locale.ROOT, bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> "%.1f MB".format(Locale.ROOT, bytes / 1_048_576.0)
        else -> "%.1f KB".format(Locale.ROOT, bytes / 1_024.0)
    }

    private fun safeError(error: Throwable): String = SecretRedactor.redact(
        (error.message ?: error.javaClass.simpleName).replace(Regex("\\s+"), " ").take(260),
        260
    )

    private val URL_PATTERN = Regex("(?i)https?://[^\\s<>()\\[\\]{}]+")
}
