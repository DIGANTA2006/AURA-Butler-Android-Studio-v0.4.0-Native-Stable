package `in`.diganta.aurabutler.ui

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.AddAlert
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Fastfood
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.ScreenSearchDesktop
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import `in`.diganta.aurabutler.ui.glass.tilt3D
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import `in`.diganta.aurabutler.screen.ScreenCaptureService
import `in`.diganta.aurabutler.telephony.AuraPhoneActivity
import `in`.diganta.aurabutler.ButlerViewModel
import `in`.diganta.aurabutler.background.WakeWordService
import `in`.diganta.aurabutler.domain.ActionSafetyPolicy
import `in`.diganta.aurabutler.model.ActionHistoryItem
import `in`.diganta.aurabutler.model.ActionKind
import `in`.diganta.aurabutler.model.ActionRisk
import `in`.diganta.aurabutler.model.AppTab
import `in`.diganta.aurabutler.model.AuraUiState
import `in`.diganta.aurabutler.model.ButlerAction
import `in`.diganta.aurabutler.intelligence.ProactiveEngine
import `in`.diganta.aurabutler.data.ApiKeyChecker
import `in`.diganta.aurabutler.data.ApiKeyValidator
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.image.ImageSettings
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.model.ChatMessage
import `in`.diganta.aurabutler.model.MemoryItem
import `in`.diganta.aurabutler.model.ReminderItem
import `in`.diganta.aurabutler.model.Sender
import `in`.diganta.aurabutler.ui.theme.AuraGold
import `in`.diganta.aurabutler.ui.theme.AuraGreen
import `in`.diganta.aurabutler.voice.Speaker
import `in`.diganta.aurabutler.voice.SpeechLanguageSupport
import `in`.diganta.aurabutler.voice.VoiceTimingDiagnostics
import `in`.diganta.aurabutler.voice.VoiceManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// Settings screen and its switch rows.
// Split out of AuraApp.kt in Phase 9. Same package; internal visibility lets the other screens use it.

// Enumerates installed apps for the notification allowlist. Each label lookup is a
// binder call, so this must run off the main thread.
private fun loadInstalledAppLabels(context: Context): List<Pair<String, String>> =
    runCatching {
        val packageManager = context.packageManager
        packageManager
            .getInstalledApplications(PackageManager.MATCH_ALL)
            .filter { it.packageName != context.packageName }
            .map { app ->
                app.packageName to runCatching {
                    packageManager.getApplicationLabel(app).toString()
                }.getOrDefault(app.packageName)
            }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(Locale.ROOT) }
    }.getOrDefault(emptyList())

@Composable
private fun KeyCheckRow(label: String, key: String, status: String?, onTest: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(
                status ?: if (key.isBlank()) "Not entered" else "Not tested yet",
                style = MaterialTheme.typography.bodySmall
            )
        }
        OutlinedButton(onClick = onTest, enabled = key.isNotBlank()) {
            Text("Test")
        }
    }
}

// Tests use the values currently on screen, so a key can be checked before it is saved.
// Nothing is saved until the user taps Save on-device settings.
@Composable
private fun ApiKeyChecksCard(
    draft: ButlerSettings,
    openAiKey: String,
    onOpenAiKeyChange: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf(emptyMap<ApiKeyChecker.Service, String>()) }

    fun runCheck(service: ApiKeyChecker.Service, key: String, endpoint: String) {
        statuses = statuses + (service to "Checking...")
        scope.launch {
            val result = withContext(Dispatchers.IO) { ApiKeyChecker.check(service, key, endpoint) }
            statuses = statuses + (service to result.message)
        }
    }

    val checks = listOf(
        Triple(ApiKeyChecker.Service.GEMINI, draft.geminiApiKey, ""),
        Triple(ApiKeyChecker.Service.GROQ, draft.groqApiKey, ""),
        Triple(ApiKeyChecker.Service.NVIDIA, draft.nvidiaApiKey, ""),
        Triple(ApiKeyChecker.Service.PRIVATE_CHAT, draft.localAiApiKey, draft.localAiEndpoint),
        Triple(ApiKeyChecker.Service.GNEWS, draft.gnewsApiKey, ""),
        Triple(ApiKeyChecker.Service.YOUTUBE, draft.youtubeApiKey, "")
    )

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("API keys and image setup", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Test a key before you rely on it. A test sends one read-only request using the value shown here.",
                style = MaterialTheme.typography.bodySmall
            )
            checks.forEach { (service, key, endpoint) ->
                Spacer(Modifier.height(10.dp))
                KeyCheckRow(
                    label = service.label,
                    key = key,
                    status = statuses[service],
                    onTest = { runCheck(service, key, endpoint) }
                )
            }
            Spacer(Modifier.height(14.dp))
            Text("Image generation (OpenAI fallback)", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = openAiKey,
                onValueChange = onOpenAiKeyChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI API key (paid image fallback)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            Spacer(Modifier.height(4.dp))
            KeyCheckRow(
                label = ApiKeyChecker.Service.OPENAI.label,
                key = openAiKey,
                status = statuses[ApiKeyChecker.Service.OPENAI],
                onTest = { runCheck(ApiKeyChecker.Service.OPENAI, openAiKey, "") }
            )
        }
    }
}

@Composable
internal fun SettingsScreen(
    settings: ButlerSettings,
    ownerVoiceEnrolled: Boolean,
    ownerVoiceEnrollmentBusy: Boolean,
    ownerVoiceStatus: String,
    onEnrollOwnerVoice: () -> Unit,
    onClearOwnerVoice: () -> Unit,
    onSave: (ButlerSettings) -> Unit,
    onTestVoice: () -> Unit
) {
    var draft by remember(settings) { mutableStateOf(settings) }
    val context = LocalContext.current
    var showNotificationAppPicker by remember { mutableStateOf(false) }
    val imageSettings = remember(context) { ImageSettings(context) }
    val routingKeyStore = remember(context) { `in`.diganta.aurabutler.data.ModelRoutingKeyStore(context) }
    var openAiDraft by remember(imageSettings) { mutableStateOf(imageSettings.openAiKey) }
    var qwenEditKeyDraft by remember(imageSettings) { mutableStateOf(imageSettings.qwenEditKey) }
    var qwenEditUrlDraft by remember(imageSettings) { mutableStateOf(imageSettings.qwenEditEndpoint) }
    var fluxKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.fluxApiKey) }
    var rivaKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.rivaTranslateApiKey) }
    var pageElementsKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.pageElementsApiKey) }
    var pageElementsUrlDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.pageElementsEndpoint) }
    var cosmosKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.cosmosApiKey) }
    var nemotronKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.nemotronApiKey) }
    var speechNimKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.speechNimApiKey) }
    var speechNimUrlDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.speechNimEndpoint) }
    var fourCastNetKeyDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.fourCastNetApiKey) }
    var fourCastNetUrlDraft by remember(routingKeyStore) { mutableStateOf(routingKeyStore.fourCastNetEndpoint) }

    // API key misplacement validation
    val apiKeyWarnings by remember(draft) {
        derivedStateOf { ApiKeyValidator.findMisplacedKeys(draft) }
    }

    // Loaded off the main thread so opening Settings never waits on the app scan.
    val notificationApps by produceState<List<Pair<String, String>>>(
        initialValue = emptyList(),
        key1 = context
    ) {
        value = withContext(Dispatchers.IO) { loadInstalledAppLabels(context) }
    }
    var lastVoiceTiming by remember {
        mutableStateOf(VoiceTimingDiagnostics.lastSummary(context))
    }

    LaunchedEffect(Unit) {
        while (true) {
            val latest = VoiceTimingDiagnostics.lastSummary(context)
            if (latest != lastVoiceTiming) {
                lastVoiceTiming = latest
            }
            delay(1_000L)
        }
    }

    val voicePackName = remember {
        runCatching {
            context.assets.open("voice/piper/VOICE_NAME.txt")
                .bufferedReader()
                .use { it.readText().trim() }
        }.getOrDefault("Piper voice metadata")
    }
    val voiceModelStatus = remember(context) {
        fun assetPresent(path: String): Boolean = runCatching {
            context.assets.open(path).use { it.read() >= 0 }
        }.getOrDefault(false)

        val groups = listOf(
            "Wake word" to listOf(
                "voice/kws/encoder.int8.onnx",
                "voice/kws/decoder.int8.onnx",
                "voice/kws/joiner.int8.onnx",
                "voice/kws/tokens.txt",
                "voice/kws/aura_keywords.txt"
            ),
            "Whisper" to listOf(
                "voice/whisper/encoder.int8.onnx",
                "voice/whisper/decoder.int8.onnx",
                "voice/whisper/tokens.txt"
            ),
            "Piper" to listOf(
                "voice/piper/model.onnx",
                "voice/piper/tokens.txt",
                "voice/piper/espeak-ng-data/phondata",
                "voice/piper/espeak-ng-data/phontab"
            )
        )
        groups.mapNotNull { (name, paths) ->
            if (paths.all(::assetPresent)) null else name
        }.let { missing ->
            if (missing.isEmpty()) "Wake word, Whisper, and Piper model assets are present."
            else "Missing model assets: ${missing.joinToString()}. AURA cannot use those offline voice engines until the compatible files are installed."
        }
    }
    val voiceModelsComplete = voiceModelStatus.startsWith("Wake word,")

    // Helper composable to show API key misplacement warning
    @Composable
    fun ApiKeyMisplacementWarning(fieldName: String, key: String, draft: ButlerSettings) {
        val result = remember(key, fieldName) { ApiKeyValidator.validate(key, fieldName) }
        if (result.isValid && result.suggestedField != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = "Info",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            result.error ?: "Key may be in wrong field",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = {
                                // Auto-move key to correct field
                                val newDraft = when (result.suggestedField) {
                                    "geminiApiKey" -> draft.copy(geminiApiKey = key, localAiApiKey = "")
                                    "groqApiKey" -> draft.copy(groqApiKey = key, localAiApiKey = "")
                                    "nvidiaApiKey" -> draft.copy(nvidiaApiKey = key, localAiApiKey = "")
                                    "localAiApiKey" -> draft.copy(localAiApiKey = key, geminiApiKey = "", groqApiKey = "", nvidiaApiKey = "")
                                    else -> draft
                                }
                                // Note: This needs to be handled by the caller
                            }
                        ) {
                            Text("Move to ${result.displayName} field")
                        }
                        OutlinedButton(
                            onClick = {
                                // Dismiss - user wants to keep it here
                            }
                        ) {
                            Text("Keep here")
                        }
                    }
                }
            }
        }
    }

    // Check for Keystore recovery notice (persists across restarts)
    var keystoreWarning by remember { mutableStateOf(false) }
    var keystoreWarningText by remember { mutableStateOf("") }
    val keystoreCoroutineScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        keystoreWarning = SecureStore.hasRecoveryNotice(context)
        keystoreWarningText = SecureStore.getRecoveryNotice(context) ?: ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PageHeading(
                title = "Private hybrid setup",
                subtitle = "Voice, wake word, commands and memory stay on-device. Your OpenAI-compatible endpoints (OpenAI, OpenRouter, Groq, etc.) are used only when their capabilities are needed."
            )
        }
        if (keystoreWarning) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = "Warning",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Encrypted storage locked",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            keystoreWarningText,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = {
                                    keystoreCoroutineScope.launch { SecureStore.clearRecoveryNotice(context) }
                                }
                            ) {
                                Text("Dismiss (Keystore restored)")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    context.startActivity(
                                        Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Text("Open Android Security Settings")
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        if (voiceModelsComplete) "Offline voice models installed" else "Offline voice models incomplete",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (voiceModelsComplete) voicePackName else "Voice metadata: $voicePackName (metadata is not a model)",
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(voiceModelStatus, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Android system Text-to-Speech may still speak using installed device voices. It does not provide the missing wake-word or Whisper models.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item { SectionTitle("Voice", Icons.Rounded.Mic) }
        item {
            SwitchRow(
                title = "Wake on \u201CAura\u201D, \u201CHey Aura\u201D or \u201COK Aura\u201D",
                subtitle = "Runs a low-power local wake listener. When Owner Voice Lock is enabled, the wake phrase can be heard from anyone, but the command is discarded unless the following speech matches your enrolled voice.",
                checked = draft.wakeWordEnabled,
                onChecked = { draft = draft.copy(wakeWordEnabled = it) }
            )
        }
        item {
            Card {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Follow-up listening window", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (draft.followUpWindowSeconds == 0) {
                            "Disabled. After a manual Talk now response, AURA returns to idle unless wake-word listening is enabled."
                        } else {
                            "After a manually started spoken reply, AURA listens for another command for ${draft.followUpWindowSeconds} seconds. Wake-word mode remains continuously available while enabled."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = draft.followUpWindowSeconds.toFloat(),
                        onValueChange = { draft = draft.copy(followUpWindowSeconds = it.toInt().coerceIn(0, 20)) },
                        valueRange = 0f..20f,
                        steps = 19
                    )
                    Text("${draft.followUpWindowSeconds} seconds", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Owner Voice Lock", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (ownerVoiceEnrolled) {
                            "Voice profile registered locally. Spoken commands can be restricted to your voice before Whisper transcription or action routing."
                        } else {
                            "Register five quality-checked samples of your voice. AURA stores only an encrypted speaker embedding; raw enrollment audio is not saved."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (ownerVoiceStatus.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            ownerVoiceStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onEnrollOwnerVoice,
                        enabled = !ownerVoiceEnrollmentBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (ownerVoiceEnrollmentBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Registering voice\u2026")
                        } else {
                            Icon(Icons.Rounded.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (ownerVoiceEnrolled) "Re-register my voice" else "Register my voice")
                        }
                    }
                    if (ownerVoiceEnrolled) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = onClearOwnerVoice,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Remove owner voice profile")
                        }
                    }
                }
            }
        }
        item {
            SwitchRow(
                title = "Only accept my enrolled voice",
                subtitle = if (ownerVoiceEnrolled) {
                    "Checks every spoken command locally against your encrypted voice profile. Unknown voices and noise are ignored before command execution."
                } else {
                    "Register your voice first, then enable this lock."
                },
                checked = draft.ownerVoiceLockEnabled && ownerVoiceEnrolled,
                enabled = ownerVoiceEnrolled && !ownerVoiceEnrollmentBusy,
                onChecked = { draft = draft.copy(ownerVoiceLockEnabled = it && ownerVoiceEnrolled) }
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            ) {
                Text(
                    "Voice Lock is an on-device speaker-verification gate, not a replacement for AURA's confirmation cards. Sensitive actions still require the existing safety checks.",
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item { PrivacyCenterEntry() }
        item {
            SwitchRow(
                title = "Speak replies",
                subtitle = "Only voice turns are spoken: the mic button or the word Aura. Typed chats stay silent. Bengali, including romanized Bengali, uses the Bengali voice.",
                checked = draft.spokenReplies,
                onChecked = { draft = draft.copy(spokenReplies = it) }
            )
        }
        item {
            Column {
                Text("Whisper language", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "auto" to "Auto",
                            "en" to "English",
                            "bn" to "Bengali",
                            "hi" to "Hindi"
                        )
                    ) { (code, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(speechLanguage = code) },
                            label = {
                                Text(if (draft.speechLanguage == code) "\u2713 $label" else label)
                            }
                        )
                    }
                }
            }
        }
        item { SectionTitle("Optional AI reasoning", Icons.Rounded.AutoAwesome) }
        item {
            SwitchRow(
                title = "Use optional AI for complex or programming questions",
                subtitle = "Local commands, encrypted memory, weather, news and Wikipedia are always tried first.",
                checked = draft.aiEnabled,
                onChecked = { draft = draft.copy(aiEnabled = it) }
            )
        }
        item {
            Column {
                Text("AI provider route", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "automatic" to "Automatic",
                            "local" to "OpenAI-compatible",
                            "gemini" to "Gemini",
                            "groq" to "Groq",
                            "nvidia" to "NVIDIA Nemotron"
                        )
                    ) { (provider, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(aiProvider = provider) },
                            label = {
                                Text(
                                    if (draft.aiProvider == provider) {
                                        "\u2713 $label"
                                    } else {
                                        label
                                    }
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Automatic tries configured NVIDIA Nemotron first, then OpenAI-compatible endpoint. Gemini/Groq are used only when you explicitly select them or enable the public-fallback switch below.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            Column {
                Text("Model reasoning depth", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "fast" to "Fast",
                            "standard" to "Standard",
                            "deep" to "Deep",
                            "reflective" to "Reflective"
                        )
                    ) { (mode, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(reasoningMode = mode) },
                            label = {
                                Text(if (draft.reasoningMode == mode) "✓ $label" else label)
                            }
                        )
                    }
                }
                Text(
                    "Deep and Reflective activate supported thinking mode on configured Nemotron and OpenAI-compatible providers. Deep Research is a separate source-gathering workflow.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            SwitchRow(
                title = "Allow public AI fallback",
                subtitle = "OFF by default. When enabled, Automatic mode may send a request to configured Gemini/Groq only if OpenAI-compatible endpoint cannot answer. Selecting Gemini or Groq directly is also explicit consent for that provider.",
                checked = draft.allowPublicAiFallback,
                onChecked = { draft = draft.copy(allowPublicAiFallback = it) }
            )
        }
        item {
            SwitchRow(
                title = "Use OpenAI-compatible endpoint",
                subtitle = "Uses your OpenAI-compatible endpoint (OpenAI, OpenRouter, Groq, custom, etc.). HTTPS cloud endpoints work directly from the phone; localhost requires ADB reverse bridge.",
                checked = draft.localAiEnabled,
                onChecked = { draft = draft.copy(localAiEnabled = it) }
            )
        }
        item {
            OutlinedTextField(
                value = draft.localAiEndpoint,
                onValueChange = { draft = draft.copy(localAiEndpoint = it.take(500)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI-compatible endpoint") },
                supportingText = {
                    Text("Default: your private OpenAI-compatible /v1/chat/completions endpoint (OpenAI, OpenRouter, Groq, etc.)")
                },
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = draft.localAiModel,
                onValueChange = { draft = draft.copy(localAiModel = it.take(120)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI-compatible model") },
                supportingText = { Text("Examples: gpt-4o, gpt-4o-mini, llama-3.3-70b, etc. Use the model ID from your provider.") },
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = draft.localAiApiKey,
                onValueChange = { draft = draft.copy(localAiApiKey = it.take(260)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI-compatible API key") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            ApiKeyMisplacementWarning("localAiApiKey", draft.localAiApiKey, draft)
        }
        item {
            SwitchRow(
                title = "Use OpenAI-compatible vision",
                subtitle = "Sends only the image or screen frame you explicitly approve to your OpenAI-compatible vision endpoint.",
                checked = draft.privateVisionEnabled,
                onChecked = { draft = draft.copy(privateVisionEnabled = it) }
            )
        }
        item {
            OutlinedTextField(
                value = draft.privateVisionEndpoint,
                onValueChange = { draft = draft.copy(privateVisionEndpoint = it.take(500)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI-compatible vision endpoint") },
                supportingText = { Text("Default: your private OpenAI-compatible vision /v1/chat/completions endpoint (OpenAI gpt-4o, etc.)") },
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = draft.privateVisionModel,
                onValueChange = { draft = draft.copy(privateVisionModel = it.take(120)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OpenAI-compatible vision model") },
                supportingText = { Text("Examples: gpt-4o, gpt-4o-mini, etc. Use the vision model ID from your provider.") },
                singleLine = true
            )
        }
        item {
            SwitchRow(
                title = "Share private memory and recent chat with AI",
                subtitle = "Off by default. When disabled, optional AI receives only the current request. Turn it on only for a provider you trust.",
                checked = draft.allowAiPrivateContext,
                onChecked = { draft = draft.copy(allowAiPrivateContext = it) }
            )
        }
        item {
            Column {
                Text("Butler response style", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "concise" to "Concise",
                            "professional" to "Professional",
                            "detailed" to "Detailed"
                        )
                    ) { (style, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(responseStyle = style) },
                            label = {
                                Text(if (draft.responseStyle == style) "\u2713 $label" else label)
                            }
                        )
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = draft.geminiApiKey,
                onValueChange = {
                    draft = draft.copy(geminiApiKey = it.take(260))
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini API key") },
                supportingText = {
                    Text(
                        "Use a Google AI Studio project key. Stored encrypted on this phone; never embedded in the APK."
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            ApiKeyMisplacementWarning("geminiApiKey", draft.geminiApiKey, draft)
        }
        item {
            Column {
                Text("Gemini model", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "gemini-3.5-flash-lite" to "Fast / low cost",
                            "gemini-3.6-flash" to "Quality / coding"
                        )
                    ) { (model, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(geminiModel = model) },
                            label = {
                                Text(
                                    if (draft.geminiModel == model) {
                                        "\u2713 $label"
                                    } else {
                                        label
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = draft.nvidiaApiKey,
                onValueChange = {
                    val key = it.take(220)
                    draft = draft.copy(
                        nvidiaApiKey = key,
                        aiEnabled = draft.aiEnabled || key.isNotBlank(),
                        privateVisionEnabled = draft.privateVisionEnabled || key.isNotBlank()
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("NVIDIA API key (automatic task routing)") },
                supportingText = {
                    Text(
                        "Dedicated encrypted keys can override the main NVIDIA key for FLUX.2 Klein image generation, Riva Translate for supported language pairs, Nemotron Page Elements layout detection, and Cosmos3 Nano media reasoning/video. Cosmos Video Studio supports text-to-video and video-to-video when a source MP4 is selected. Riva Translate does not support Bengali. Qwen general image editing uses its separate DashScope/self-hosted key. Speech NIM and FourCastNet settings are stored but have no Android runtime client in this build. Table/chart semantic extraction is a separate reasoning step, not a Page Elements capability. Cloud requests send selected prompts/images/video to the chosen provider; do not upload confidential or sensitive content."
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            ApiKeyMisplacementWarning("nvidiaApiKey", draft.nvidiaApiKey, draft)
        }
        item {
            OutlinedTextField(
                value = draft.groqApiKey,
                onValueChange = { draft = draft.copy(groqApiKey = it.take(220)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Groq API key (optional fallback)") },
                supportingText = {
                    Text("Groq chat uses the selected GPT-OSS model. Groq Vision uses Qwen 3.8 27B when Groq is selected or public fallback is explicitly enabled.")
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            ApiKeyMisplacementWarning("groqApiKey", draft.groqApiKey, draft)
        }
        item {
            Column {
                Text("Groq model", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "openai/gpt-oss-20b" to "Fast",
                            "openai/gpt-oss-120b" to "Higher quality"
                        )
                    ) { (model, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(aiModel = model) },
                            label = {
                                Text(if (draft.aiModel == model) "\u2713 $label" else label)
                            }
                        )
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Private-key note", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Google AI Pro and Gemini API quota are separate products. AURA uses the API key and quota shown in Google AI Studio. This direct-key mode is intended for your private sideloaded phone build.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Wake listener check", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "After saving wake listening, the notification must show AURA's private wake listener. " +
                            "Say \u201CAura\u201D, \u201CHey Aura\u201D or \u201COK Aura\u201D, wait for the tone, then speak the command. With Owner Voice Lock ON, non-owner speech is rejected locally.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item { SectionTitle("Unified Analyzer", Icons.Rounded.Analytics) }
        item {
            SwitchRow(
                title = "Enable Unified Analyzer",
                subtitle = "Turns on notification triage, detailed news, research, image analysis and temporal memory commands.",
                checked = draft.analyzerEnabled,
                onChecked = { draft = draft.copy(analyzerEnabled = it) }
            )
        }
        item {
            SwitchRow(
                title = "Capture notification previews",
                subtitle = "After Android grants notification access, store bounded encrypted previews for WhatsApp, mail, Slack, Jira and other apps.",
                checked = draft.notificationCaptureEnabled,
                onChecked = {
                    draft = draft.copy(notificationCaptureEnabled = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Only monitor selected apps",
                subtitle = "When enabled, AURA captures notifications only from apps you select below. Your selection is stored in encrypted settings.",
                checked = draft.notificationAppFilterEnabled,
                onChecked = {
                    draft = draft.copy(notificationAppFilterEnabled = it)
                }
            )
            OutlinedButton(
                onClick = { showNotificationAppPicker = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Choose apps (${draft.notificationAllowedPackages.size} selected)")
            }
        }
        item {
            SwitchRow(
                title = "Detailed cloud summaries",
                subtitle = "Send only selected, secret-redacted notification text to Gemini when you explicitly request a detailed summary.",
                checked = draft.cloudAnalyzerSummaries,
                onChecked = {
                    draft = draft.copy(cloudAnalyzerSummaries = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Proactive important alerts",
                subtitle = "Locally classify urgent, deadline, security, payment, appointment and college notifications and show a private AURA alert.",
                checked = draft.proactiveAnalyzerAlerts,
                onChecked = {
                    draft = draft.copy(proactiveAnalyzerAlerts = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Tell me important messages immediately",
                subtitle = "AURA speaks an alert only for important WhatsApp, mail and college notifications (college, classroom, exam, notice and similar). Other apps stay on screen. Runs fully on the phone.",
                checked = draft.importantMessageVoiceAlerts,
                onChecked = {
                    draft = draft.copy(importantMessageVoiceAlerts = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Read message details while phone is locked",
                subtitle = "OFF is safer: on the lock screen AURA says only the app and sender. Turn this ON only if you want the message preview spoken aloud while locked.",
                checked = draft.importantMessageSpeakDetailsWhenLocked,
                enabled = draft.importantMessageVoiceAlerts,
                onChecked = {
                    draft = draft.copy(importantMessageSpeakDetailsWhenLocked = it)
                }
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Text(
                    "Important-message attention runs from Android Notification Access. AURA filters promotional noise, masks secret-like text, avoids speaking during an active call, and keeps the visual alert even when voice announcement is skipped.",
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            SwitchRow(
                title = "Scheduled private digests",
                subtitle = "Use Android WorkManager to create inexact battery-aware important-notification digests in the background.",
                checked = draft.scheduledAnalyzerDigests,
                onChecked = {
                    draft = draft.copy(scheduledAnalyzerDigests = it)
                }
            )
        }
        item {
            Column {
                Text("Notification history retention", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(1, 3, 7, 14, 30)) { days ->
                        AssistChip(
                            onClick = {
                                draft = draft.copy(notificationRetentionDays = days)
                            },
                            label = {
                                Text(
                                    if (draft.notificationRetentionDays == days) {
                                        "\u2713 $days day" + if (days == 1) "" else "s"
                                    } else {
                                        "$days day" + if (days == 1) "" else "s"
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
        item {
            SwitchRow(
                title = "Screen and image analysis",
                subtitle = "OpenAI-compatible vision first, then NVIDIA when configured. Gemini and Groq Vision are available only when their provider is selected or public AI fallback is explicitly enabled.",
                checked = draft.screenAnalysisEnabled,
                onChecked = {
                    draft = draft.copy(screenAnalysisEnabled = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Deep research",
                subtitle = "Uses GNews live headlines + Nemotron 3 Ultra (or Gemini) for synthesis. No Modal/Aura Cloud required. Configure NVIDIA or Gemini API key in Settings.",
                checked = draft.researchEnabled,
                onChecked = { draft = draft.copy(researchEnabled = it) }
            )
        }
        item {
            OutlinedTextField(
                value = draft.researchEndpoint,
                onValueChange = { draft = draft.copy(researchEndpoint = it) },
                label = { Text("Custom research endpoint (optional)") },
                supportingText = { Text("Optional: override with a custom OpenAI-compatible /v1/chat/completions endpoint for research synthesis.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Column {
                Text("Research depth", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "quick" to "Quick",
                            "standard" to "Standard",
                            "deep" to "Deep",
                            "exhaustive" to "Exhaustive"
                        )
                    ) { (mode, label) ->
                        AssistChip(
                            onClick = { draft = draft.copy(researchMode = mode) },
                            label = {
                                Text(if (draft.researchMode == mode) "\u2713 $label" else label)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Quick: concise answer, fewer sources. Standard: balanced. Deep: thorough with verification. Exhaustive: maximum sources and analysis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            SwitchRow(
                title = "Temporal memory history",
                subtitle = "Keep encrypted previous versions when a saved preference or fact changes instead of erasing the timeline.",
                checked = draft.temporalMemoryEnabled,
                onChecked = {
                    draft = draft.copy(temporalMemoryEnabled = it)
                }
            )
        }
        item { SectionTitle("Live news and weather", Icons.Rounded.Language) }
        item {
            OutlinedTextField(
                value = draft.gnewsApiKey,
                onValueChange = {
                    draft = draft.copy(
                        gnewsApiKey = it.take(260)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("GNews free API key (optional)") },
                supportingText = {
                    Text(
                        "Stored encrypted. AURA uses the GNews API when configured and automatically falls back to a keyless India news RSS feed. The free plan may deliver delayed stories."
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Weather API",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Open-Meteo needs no key for this private build. Ask for current weather or a 3-to-16-day forecast, including a 10-day forecast."
                    )
                }
            }
        }
        item { SectionTitle("Smart interaction", Icons.Rounded.AutoAwesome) }
        item {
            SwitchRow(
                title = "Correct command spelling",
                subtitle = "Conservatively repairs common voice and typing mistakes such as Wataop, vollume, onscren, translet, Pasuri and sumarize without rewriting long general questions.",
                checked = draft.smartCommandCorrection,
                onChecked = { draft = draft.copy(smartCommandCorrection = it) }
            )
        }
        item {
            SwitchRow(
                title = "AI command repair",
                subtitle = "When a short command remains unclear, Gemini may correct only the wording and return it to AURA's local parser and safety policy. Requires optional AI and a Gemini key.",
                checked = draft.aiCommandRepairEnabled,
                onChecked = {
                    draft = draft.copy(aiCommandRepairEnabled = it)
                }
            )
        }
        item {
            SwitchRow(
                title = "Automatically play exact YouTube result",
                subtitle = "Resolve a spoken song or video title to one YouTube video and open it directly. Falls back to search results when confidence or API access is insufficient.",
                checked = draft.autoPlayYouTube,
                onChecked = {
                    draft = draft.copy(autoPlayYouTube = it)
                }
            )
        }
        item {
            OutlinedTextField(
                value = draft.youtubeApiKey,
                onValueChange = {
                    draft = draft.copy(
                        youtubeApiKey = it.take(260)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("YouTube Data API key") },
                supportingText = {
                    Text(
                        "Enable YouTube Data API v3 in your Google Cloud project. Stored encrypted. When blank, AURA may try the Gemini project key and otherwise opens search results."
                    )
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
        }
        item {
            SwitchRow(
                title = "Dry butler banter",
                subtitle = "Adds occasional original, restrained humour to normal device commands. Serious, urgent, security, payment, medical, research and news replies stay direct.",
                checked = draft.butlerBanterEnabled,
                onChecked = { draft = draft.copy(butlerBanterEnabled = it) }
            )
        }
        item {
            Column {
                Text("Banter level", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "Off", 1 to "Subtle", 2 to "Playful")) { option ->
                        AssistChip(
                            onClick = {
                                draft = draft.copy(butlerBanterLevel = option.first)
                            },
                            label = {
                                Text(
                                    if (draft.butlerBanterLevel == option.first) {
                                        "\u2713 ${option.second}"
                                    } else {
                                        option.second
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Full-mail and enterprise connectors", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "This build analyzes Gmail, Slack and Jira notification previews. Reading complete historical Gmail mailboxes or autonomously changing Slack/Jira requires separate OAuth clients and approved service credentials; AURA never asks for account passwords.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item { SectionTitle("How AURA addresses you", Icons.Rounded.AutoAwesome) }
        item {
            OutlinedTextField(
                value = draft.preferredName,
                onValueChange = { draft = draft.copy(preferredName = it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Your name") },
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = draft.formOfAddress,
                onValueChange = { draft = draft.copy(formOfAddress = it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Form of address") },
                supportingText = { Text("Example: Diganta") },
                singleLine = true
            )
        }
        item {
            OutlinedTextField(
                value = draft.homeCity,
                onValueChange = { draft = draft.copy(homeCity = it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Home city or area") },
                supportingText = { Text("Used only when a request needs local context.") },
                singleLine = true
            )
        }
        item { SectionTitle("Behaviour", Icons.Rounded.Settings) }
        item {
            Card {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Native cellular phone", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Manage SIM calls through Android Telecom. AURA requires your explicit default-phone approval. Cellular call audio is not available to ordinary apps, so AI conversations and recording are not offered on SIM calls.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(context, AuraPhoneActivity::class.java)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open AURA Native Phone")
                    }
                }
            }
        }
        item {
            SwitchRow(
                title = "Background reminders",
                subtitle = "Allow approved reminders to notify you after the app closes.",
                checked = draft.backgroundReminders,
                onChecked = { draft = draft.copy(backgroundReminders = it) }
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Android 11 background voice", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "When wake listening is on, Android must show \u201CAURA private wake listening.\u201D " +
                            "This is the safe foreground-microphone rule. On Vivo, also set AURA\u2019s battery use to Unrestricted so the system does not stop it.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onTestVoice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Test AURA voice")
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "Last voice timing",
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        lastVoiceTiming.ifBlank {
                            "No completed speech sample yet. Tap Test AURA voice, wait for it to finish, then this card will show the real AI, startup and speaking time."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item {
            ModelRoutingKeysCard(
                hasNvidiaMasterKey = draft.nvidiaApiKey.isNotBlank(),
                qwenEditKey = qwenEditKeyDraft,
                onQwenEditKeyChange = { qwenEditKeyDraft = it.take(260) },
                qwenEditUrl = qwenEditUrlDraft,
                onQwenEditUrlChange = { qwenEditUrlDraft = it.take(320) },
                fluxKey = fluxKeyDraft,
                onFluxKeyChange = { fluxKeyDraft = it.take(260) },
                rivaKey = rivaKeyDraft,
                onRivaKeyChange = { rivaKeyDraft = it.take(260) },
                pageElementsKey = pageElementsKeyDraft,
                onPageElementsKeyChange = { pageElementsKeyDraft = it.take(260) },
                pageElementsUrl = pageElementsUrlDraft,
                onPageElementsUrlChange = { pageElementsUrlDraft = it.take(320) },
                cosmosKey = cosmosKeyDraft,
                onCosmosKeyChange = { cosmosKeyDraft = it.take(260) },
                nemotronKey = nemotronKeyDraft,
                onNemotronKeyChange = { nemotronKeyDraft = it.take(260) },
                speechNimKey = speechNimKeyDraft,
                onSpeechNimKeyChange = { speechNimKeyDraft = it.take(260) },
                speechNimUrl = speechNimUrlDraft,
                onSpeechNimUrlChange = { speechNimUrlDraft = it.take(320) },
                fourCastNetKey = fourCastNetKeyDraft,
                onFourCastNetKeyChange = { fourCastNetKeyDraft = it.take(260) },
                fourCastNetUrl = fourCastNetUrlDraft,
                onFourCastNetUrlChange = { fourCastNetUrlDraft = it.take(320) }
            )
        }
        item {
            ApiKeyChecksCard(
                draft = draft,
                openAiKey = openAiDraft,
                onOpenAiKeyChange = { openAiDraft = it.take(260) }
            )
        }
        item {
            Button(
                onClick = {
                    imageSettings.openAiKey = openAiDraft
                    imageSettings.qwenEditKey = qwenEditKeyDraft
                    imageSettings.qwenEditEndpoint = qwenEditUrlDraft
                    routingKeyStore.fluxApiKey = fluxKeyDraft
                    routingKeyStore.rivaTranslateApiKey = rivaKeyDraft
                    routingKeyStore.pageElementsApiKey = pageElementsKeyDraft
                    routingKeyStore.pageElementsEndpoint = pageElementsUrlDraft
                    routingKeyStore.cosmosApiKey = cosmosKeyDraft
                    routingKeyStore.nemotronApiKey = nemotronKeyDraft
                    routingKeyStore.speechNimApiKey = speechNimKeyDraft
                    routingKeyStore.speechNimEndpoint = speechNimUrlDraft
                    routingKeyStore.fourCastNetApiKey = fourCastNetKeyDraft
                    routingKeyStore.fourCastNetEndpoint = fourCastNetUrlDraft
                    onSave(draft)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Save on-device settings")
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showNotificationAppPicker) {
        AlertDialog(
            onDismissRequest = { showNotificationAppPicker = false },
            title = { Text("Apps AURA may monitor") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (notificationApps.isEmpty()) {
                        Text(
                            "No installed apps are visible. Check package visibility in the Android build.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    notificationApps.forEach { (packageName, appLabel) ->
                        val selected = packageName in draft.notificationAllowedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val updated = draft.notificationAllowedPackages.toMutableSet()
                                    if (selected) updated.remove(packageName) else updated.add(packageName)
                                    draft = draft.copy(notificationAllowedPackages = updated)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(appLabel, fontWeight = FontWeight.Medium)
                                Text(
                                    packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { checked ->
                                    val updated = draft.notificationAllowedPackages.toMutableSet()
                                    if (checked) updated.add(packageName) else updated.remove(packageName)
                                    draft = draft.copy(notificationAllowedPackages = updated)
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotificationAppPicker = false }) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNotificationAppPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChecked: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onChecked,
                enabled = enabled
            )
        }
    }
}
