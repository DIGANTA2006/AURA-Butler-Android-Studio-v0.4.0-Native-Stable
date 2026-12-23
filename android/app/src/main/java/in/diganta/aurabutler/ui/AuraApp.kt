package `in`.diganta.aurabutler.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Movie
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import `in`.diganta.aurabutler.ui.glass.AuraGlassThemeOverlay
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import `in`.diganta.aurabutler.ui.CallHistoryScreen
import `in`.diganta.aurabutler.callassistant.CallAssistantScreen
import `in`.diganta.aurabutler.ui.glass.GlassSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import kotlinx.coroutines.delay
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
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.runtime.OperatingMode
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraApp(
    viewModel: ButlerViewModel,
    initialDialNumber: String = "",
    onDialNumberHandled: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val snackbarHost = remember { SnackbarHostState() }
    val speaker = remember { Speaker(context) }
    val voiceManager = remember { VoiceManager(context) }
    var clearDialogVisible by remember { mutableStateOf(false) }
    var notificationAction by remember { mutableStateOf<ButlerAction?>(null) }
    var cameraAction by remember { mutableStateOf<ButlerAction?>(null) }
    var pendingWakeSettings by remember { mutableStateOf<ButlerSettings?>(null) }
    var pendingImageAction by remember { mutableStateOf<ButlerAction?>(null) }
    var pendingScreenAction by remember { mutableStateOf<ButlerAction?>(null) }
    var pendingScreenPrompt by remember { mutableStateOf("") }
    var pendingScreenMode by remember { mutableStateOf("analyze") }
    var pendingOutboundCallAction by remember { mutableStateOf<ButlerAction?>(null) }
    var clearAnalyzerDialogVisible by remember { mutableStateOf(false) }
    var showCallAssistant by remember { mutableStateOf(false) }

    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceManager.start(state.settings.speechLanguage)
        } else {
            viewModel.showMessage("Microphone permission is required for voice input.")
        }
    }

    val wakePermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val settings = pendingWakeSettings
        pendingWakeSettings = null
        val microphoneGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        if (settings != null && microphoneGranted) {
            viewModel.saveSettings(settings)
            WakeWordService.setEnabled(context, true)
        } else {
            viewModel.showMessage(
                "Microphone permission is required for \u201CAura\u201D wake listening."
            )
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = notificationAction
        notificationAction = null
        if (granted && action != null) {
            viewModel.approveAction(action)
        } else {
            viewModel.showMessage(
                "Notification permission is required before AURA can deliver reminders."
            )
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = cameraAction
        cameraAction = null
        if (granted && action != null) {
            viewModel.approveAction(action)
        } else {
            viewModel.showMessage(
                "Camera permission is required to control the flashlight."
            )
        }
    }

    val outboundCallPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val action = pendingOutboundCallAction
        pendingOutboundCallAction = null
        val allGranted = results.values.all { it } &&
            action != null &&
            listOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.RECORD_AUDIO
            ).all { permission ->
                ContextCompat.checkSelfPermission(context, permission) ==
                    PackageManager.PERMISSION_GRANTED
            }
        if (allGranted && action != null) {
            viewModel.approveAction(action)
        } else {
            viewModel.showMessage(
                "Call phone, phone state, and microphone permissions are required for AURA-assisted booking calls."
            )
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val action = pendingImageAction
        pendingImageAction = null
        if (uri != null && action != null) {
            val approvedAction = viewModel.beginPrivateAnalysisAction(action)
            if (approvedAction != null) {
                viewModel.analyzeImageUri(
                    uri = uri,
                    prompt = approvedAction.payload["prompt"].orEmpty()
                )
            } else {
                viewModel.showMessage("That image-analysis approval is no longer valid.")
            }
        } else if (action != null) {
            viewModel.showMessage("Image selection was cancelled.")
        }
    }

    var pendingDocumentUri by remember { mutableStateOf<Uri?>(null) }
    var pendingDocumentPrompt by remember { mutableStateOf("") }
    var showDocumentPromptDialog by remember { mutableStateOf(false) }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingDocumentUri = uri
            pendingDocumentPrompt = state.input
            showDocumentPromptDialog = true
        } else {
            viewModel.showMessage("File selection was cancelled.")
        }
    }

    val screenCapturePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingScreenAction
        pendingScreenAction = null
        if (
            action != null &&
            result.resultCode == Activity.RESULT_OK &&
            result.data != null
        ) {
            val approvedAction = viewModel.beginPrivateAnalysisAction(action)
            if (approvedAction == null) {
                viewModel.showMessage("That screen-analysis approval is no longer valid.")
                return@rememberLauncherForActivityResult
            }
            pendingScreenPrompt = approvedAction.payload["prompt"].orEmpty()
            pendingScreenMode = approvedAction.payload["mode"].orEmpty().ifBlank { "analyze" }
            val captureWidth = (configuration.screenWidthDp * density.density).roundToInt()
            val captureHeight = (configuration.screenHeightDp * density.density).roundToInt()
            val captureDensityDpi = (density.density * 160f).roundToInt()
            ScreenCaptureService.start(
                context = context,
                resultCode = result.resultCode,
                resultData = result.data!!,
                width = captureWidth,
                height = captureHeight,
                density = captureDensityDpi,
                captureDelayMs = 5_000L
            )
            // Put AURA behind the target app instead of immediately capturing its
            // own consent/result screen. During the countdown the owner can switch
            // apps normally, including from Android Studio screen mirroring.
            (context as? Activity)?.moveTaskToBack(true)
        } else if (action != null) {
            viewModel.showMessage("Screen sharing was cancelled. Nothing was captured.")
        }
    }

    SideEffect {
        voiceManager.onListeningChanged = viewModel::setListening
        voiceManager.onResult = viewModel::submitVoiceText
        voiceManager.onErrorMessage = viewModel::showMessage
        voiceManager.onStatusMessage = viewModel::showMessage
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                when (intent?.action) {
                    ScreenCaptureService.ACTION_CAPTURE_COMPLETE -> {
                        val path = intent.getStringExtra(
                            ScreenCaptureService.EXTRA_PATH
                        ).orEmpty()
                        if (path.isNotBlank()) {
                            if (pendingScreenMode == "save") {
                                viewModel.saveScreenshotFile(path)
                            } else {
                                viewModel.analyzeScreenFile(
                                    path = path,
                                    prompt = pendingScreenPrompt
                                )
                            }
                            pendingScreenPrompt = ""
                            pendingScreenMode = "analyze"
                        }
                    }

                    ScreenCaptureService.ACTION_CAPTURE_FAILED -> {
                        val message = intent.getStringExtra(
                            ScreenCaptureService.EXTRA_ERROR
                        ).orEmpty().ifBlank { "Screen capture failed." }
                        pendingScreenPrompt = ""
                        pendingScreenMode = "analyze"
                        viewModel.showMessage(message)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ScreenCaptureService.ACTION_CAPTURE_COMPLETE)
            addAction(ScreenCaptureService.ACTION_CAPTURE_FAILED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceManager.destroy()
            speaker.shutdown()
        }
    }

    LaunchedEffect(state.transientMessage) {
        state.transientMessage?.let {
            snackbarHost.showSnackbar(it)
            viewModel.consumeTransientMessage()
        }
    }

    LaunchedEffect(state.speechSequence) {
        state.speechText?.takeIf { state.speechSequence == state.voiceSpeechSequence }?.let { text ->
            if (state.settings.wakeWordEnabled) {
                // Route speech through the service so it can release the wake
                // model before Piper allocates its native model.
                WakeWordService.speak(context, text)
            } else {
                speaker.speak(text, state.settings.speechLanguage) {
                    viewModel.showMessage(
                        SpeechLanguageSupport.voiceUnavailableMessage(text, state.settings.speechLanguage)
                    )
                }
            }
        }
    }

    fun requestVoice() {
        if (state.settings.wakeWordEnabled) {
            WakeWordService.captureNow(context)
            viewModel.showMessage("Listen for the tone, then speak your command.")
            return
        }
        if (
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            voiceManager.start(state.settings.speechLanguage)
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun saveSettings(settings: ButlerSettings) {
        if (!settings.wakeWordEnabled) {
            viewModel.saveSettings(settings)
            WakeWordService.setEnabled(context, false)
            return
        }
        val missingPermissions = buildList {
            if (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (
                Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missingPermissions.isNotEmpty()) {
            // Save everything now, API keys included, with wake listening off. The wake switch turns
            // on only after the permission is granted, so a denial can no longer discard the draft.
            viewModel.saveSettings(settings.copy(wakeWordEnabled = false))
            pendingWakeSettings = settings
            wakePermissions.launch(missingPermissions.toTypedArray())
        } else {
            viewModel.saveSettings(settings)
            WakeWordService.setEnabled(context, true)
        }
    }

    fun approve(action: ButlerAction) {
        if (
            action.kind == ActionKind.DIAL_PHONE &&
            action.payload["assistantBooking"] == "true"
        ) {
            val required = listOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.RECORD_AUDIO
            )
            val missing = required.filter { permission ->
                ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) {
                viewModel.approveAction(action)
            } else {
                pendingOutboundCallAction = action
                outboundCallPermissions.launch(missing.toTypedArray())
            }
            return
        }
        if (action.kind == ActionKind.ANALYZE_IMAGE) {
            pendingImageAction = action
            imagePicker.launch("image/*")
            return
        }
        if (
            action.kind == ActionKind.ANALYZE_SCREEN ||
            action.kind == ActionKind.CAPTURE_SCREEN
        ) {
            pendingScreenAction = action
            val manager = context.getSystemService(
                MediaProjectionManager::class.java
            )
            screenCapturePermission.launch(manager.createScreenCaptureIntent())
            return
        }
        if (action.kind == ActionKind.REMINDER && !state.settings.backgroundReminders) {
            viewModel.showMessage(
                "Enable background reminders in Settings before scheduling this reminder."
            )
        } else if (
            action.kind == ActionKind.REMINDER &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationAction = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (
            action.kind == ActionKind.FLASHLIGHT &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            cameraAction = action
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else {
            viewModel.approveAction(action)
        }
    }

    var showChatHub by remember { mutableStateOf(false) }
    ChatHubSheet(viewModel = viewModel, visible = showChatHub, onDismiss = { showChatHub = false })
    var showFileTools by remember { mutableStateOf(false) }
    FileToolsSheet(visible = showFileTools, onDismiss = { showFileTools = false })
    var showImageStudio by remember { mutableStateOf(false) }
    ImageStudioSheet(
        visible = showImageStudio,
        nvidiaKey = state.settings.nvidiaApiKey,
        geminiKey = state.settings.geminiApiKey,
        cloudAllowed = state.settings.aiEnabled && state.settings.operatingMode != OperatingMode.DEVICE_ONLY,
        onDismiss = { showImageStudio = false }
    )
    var showMediaDocStudio by remember { mutableStateOf(false) }
    MediaDocStudioSheet(
        visible = showMediaDocStudio,
        nvidiaKey = state.settings.nvidiaApiKey,
        geminiKey = state.settings.geminiApiKey,
        cloudAllowed = state.settings.aiEnabled && state.settings.operatingMode != OperatingMode.DEVICE_ONLY,
        onDismiss = { showMediaDocStudio = false }
    )
    var showCosmosVideoStudio by remember { mutableStateOf(false) }
    CosmosVideoStudioSheet(
        visible = showCosmosVideoStudio,
        nvidiaKey = state.settings.nvidiaApiKey,
        cloudAllowed = state.settings.aiEnabled && state.settings.operatingMode != OperatingMode.DEVICE_ONLY,
        onDismiss = { showCosmosVideoStudio = false }
    )
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    AuraGlassThemeOverlay {
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
            ) {
                Text(
                    text = "AURA tools",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 28.dp, top = 24.dp, bottom = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Chats") },
                    icon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showChatHub = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text("File tools") },
                    icon = { Icon(Icons.Rounded.Build, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showFileTools = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text(if (state.deepThink) "Deep think: on" else "Deep think: off") },
                    icon = { Icon(Icons.Rounded.Psychology, contentDescription = null) },
                    selected = state.deepThink,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        viewModel.toggleDeepThink()
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Image studio") },
                    icon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showImageStudio = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Cosmos video studio") },
                    icon = { Icon(Icons.Rounded.Movie, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showCosmosVideoStudio = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Doc & video studio") },
                    icon = { Icon(Icons.Rounded.Analytics, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showMediaDocStudio = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Clear conversation") },
                    icon = { Icon(Icons.Rounded.ClearAll, contentDescription = null) },
                    selected = false,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        clearDialogVisible = true
                    }
                )
                NavigationDrawerItem(
                    label = { Text("Call Assistant") },
                    icon = { Icon(Icons.Rounded.Call, contentDescription = null) },
                    selected = showCallAssistant,
                    onClick = {
                        drawerScope.launch { drawerState.close() }
                        showCallAssistant = true
                    }
                )
            }
        }
    ) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (!showCallAssistant) {
                TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(AuraGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "A",
                                color = AuraGold,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "AURA",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { drawerScope.launch { drawerState.open() } }) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Open menu")
                    }
                }
                )
            }
        },
        bottomBar = {
            if (!showCallAssistant) {
                GlassSurface(
                modifier = Modifier.tilt3D(maxDegrees = 4f),
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            ) {
            NavigationBar(
                containerColor = androidx.compose.ui.graphics.Color.Transparent
            ) {
                AppTab.entries.forEach { tab ->
                    val (label, icon) = when (tab) {
                        AppTab.BUTLER -> "Butler" to Icons.Rounded.AutoAwesome
                        AppTab.ANALYZER -> "Analyze" to Icons.Rounded.Analytics
                        AppTab.PLANS -> "Plans" to Icons.AutoMirrored.Rounded.EventNote
                        AppTab.MEMORY -> "Memory" to Icons.Rounded.Psychology
                        AppTab.CALL_HISTORY -> "Calls" to Icons.Rounded.Call
                        AppTab.MAINTENANCE -> "Health" to Icons.Rounded.Security
                        AppTab.SETTINGS -> "Settings" to Icons.Rounded.Settings
                    }
                    NavigationBarItem(
                        selected = state.selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = {
                            Text(
                                label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                fontSize = 9.sp
                            )
                        },
                        alwaysShowLabel = configuration.screenWidthDp >= 440
                    )
                }
                }
            }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            if (showCallAssistant) {
                CallAssistantScreen(
                    settings = state.settings,
                    onBack = { showCallAssistant = false },
                    onSave = { updated ->
                        viewModel.saveSettingsAndThen(updated) {
                            if (updated.callAssistant.enabled) {
                                `in`.diganta.aurabutler.callassistant.CallAssistantServiceOps.start(context)
                            } else {
                                `in`.diganta.aurabutler.callassistant.CallAssistantServiceOps.stop(context)
                            }
                        }
                    },
                    onStartAssistant = {},
                    onStopAssistant = {},
                    onStartOutboundBooking = { details ->
                        runCatching {
                            `in`.diganta.aurabutler.callassistant.CallAssistantServiceOps.startOutboundBooking(
                                context = context,
                                phoneNumber = details.phoneNumber,
                                purpose = details.purpose,
                                language = details.language,
                                preferredDateTime = details.preferredDateTime,
                                recipientName = details.recipientName
                            )
                        }.onSuccess {
                            viewModel.showMessage(
                                "AURA is starting the SIM booking call. Audio conversation depends on your phone's call-audio routing."
                            )
                        }.onFailure {
                            viewModel.showMessage(
                                "AURA could not start the booking call: ${it.message ?: "unknown error"}"
                            )
                        }
                    },
                    onReportSelected = { reportId ->
                        viewModel.showMessage("Call report $reportId")
                    }
                )
            } else {
                when (state.selectedTab) {
                AppTab.BUTLER -> ButlerScreen(
                    state = state,
                    onInput = viewModel::setInput,
                    onSend = viewModel::submitCurrentInput,
                    onQuickPrompt = viewModel::submitText,
                    onVoice = ::requestVoice,
                    onStopVoice = voiceManager::stop,
                    onAttach = { documentPicker.launch(arrayOf("*/*")) },
                    onApprove = ::approve,
                    onReject = viewModel::rejectAction,
                    onAcceptSuggestion = viewModel::acceptProactiveSuggestion,
                    onDismissSuggestion = viewModel::dismissProactiveSuggestion
                )

                AppTab.ANALYZER -> AnalyzerScreen(
                    state = state,
                    onPrompt = viewModel::submitText,
                    onRefresh = viewModel::refreshAnalyzerStatus,
                    onOpenNotificationAccess = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        )
                    },
                    onClearHistory = { clearAnalyzerDialogVisible = true }
                )

                AppTab.PLANS -> PlansScreen(
                    reminders = state.reminders,
                    history = state.actionHistory,
                    onRemoveReminder = viewModel::removeReminder
                )

                AppTab.MEMORY -> MemoryScreen(
                    memories = state.memories,
                    onRemove = viewModel::removeMemory
                )

                AppTab.CALL_HISTORY -> CallHistoryScreen(
                    onBack = { viewModel.selectTab(AppTab.BUTLER) },
                    initialDialNumber = initialDialNumber,
                    onInitialDialNumberHandled = onDialNumberHandled
                )

                AppTab.MAINTENANCE -> MaintenanceScreen(
                    onOpenFileTools = { showFileTools = true },
                    onOpenImageStudio = { showImageStudio = true }
                )

                AppTab.SETTINGS -> SettingsScreen(
                    settings = state.settings,
                    ownerVoiceEnrolled = state.ownerVoiceEnrolled,
                    ownerVoiceEnrollmentBusy = state.ownerVoiceEnrollmentBusy,
                    ownerVoiceStatus = state.ownerVoiceStatus,
                    onEnrollOwnerVoice = viewModel::enrollOwnerVoice,
                    onClearOwnerVoice = viewModel::clearOwnerVoice,
                    onSave = ::saveSettings,
                    onTestVoice = {
                        VoiceTimingDiagnostics.noteAiLatency(context, 0L)
                        viewModel.showMessage(
                            "Preparing AURA's local voice. The timing card in Settings updates when speech finishes."
                        )
                        val testText = when (state.settings.speechLanguage.lowercase()) {
                            "bn" -> "\u0986\u09AE\u09BF \u0985\u09B0\u09BE\u0964 \u0986\u09AA\u09A8\u09BE\u09B0 \u09B8\u09C7\u09AC\u09BE\u09AF\u09BC \u09AA\u09CD\u09B0\u09B8\u09CD\u09A4\u09C1\u09A4\u0964 \u0986\u09AE\u09BE\u09B0 \u09AC\u09BE\u0982\u09B2\u09BE \u0995\u09A3\u09CD\u09A0 \u0995\u09BE\u099C \u0995\u09B0\u099B\u09C7\u0964"
                            "hi" -> "\u092E\u0948\u0902 \u0911\u0930\u093E \u0939\u0942\u0901\u0964 \u0906\u092A\u0915\u0940 \u0938\u0947\u0935\u093E \u092E\u0947\u0902 \u0924\u0948\u092F\u093E\u0930 \u0939\u0942\u0901\u0964 \u092E\u0947\u0930\u0940 \u0939\u093F\u0902\u0926\u0940 \u0906\u0935\u093E\u091C\u093C \u0915\u093E\u092E \u0915\u0930 \u0930\u0939\u0940 \u0939\u0948\u0964"
                            else -> "At your service, ${state.settings.formOfAddress}. AURA voice is working."
                        }
                        if (state.settings.wakeWordEnabled) {
                            WakeWordService.speak(context, testText)
                        } else {
                            speaker.speak(testText, state.settings.speechLanguage) {
                                viewModel.showMessage(
                                    "Voice test failed. Raise media volume and check that Android Text-to-Speech is enabled."
                                )
                            }
                        }
                    }
                )
            }
            }
        }


    }
    }
    }

    if (clearDialogVisible) {
        AlertDialog(
            onDismissRequest = { clearDialogVisible = false },
            icon = { Icon(Icons.Rounded.ClearAll, contentDescription = null) },
            title = { Text("Start a fresh conversation?") },
            text = {
                Text("This clears chat history and unapproved cards. Personal memory is kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        clearDialogVisible = false
                        viewModel.clearConversation()
                    }
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { clearDialogVisible = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (clearAnalyzerDialogVisible) {
        AlertDialog(
            onDismissRequest = { clearAnalyzerDialogVisible = false },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text("Delete notification analysis history?") },
            text = {
                Text(
                    "This permanently removes AURA's encrypted notification previews from this phone. It does not delete notifications inside WhatsApp, Gmail or other apps."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clearAnalyzerDialogVisible = false
                        viewModel.clearNotificationHistory()
                    }
                ) {
                    Text("Delete encrypted history")
                }
            },
            dismissButton = {
                TextButton(onClick = { clearAnalyzerDialogVisible = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Document attachment prompt dialog - allows adding a prompt before sending
    if (showDocumentPromptDialog) {
        pendingDocumentUri?.let { uri ->
            val mime = context.contentResolver.getType(uri).orEmpty()
            val displayName = context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: "document"
            AlertDialog(
                onDismissRequest = {
                    showDocumentPromptDialog = false
                    pendingDocumentUri = null
                    pendingDocumentPrompt = ""
                },
                title = { Text("Attach document") },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("File: $displayName ($mime)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Add an optional prompt to guide AURA's analysis:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = pendingDocumentPrompt,
                            onValueChange = { pendingDocumentPrompt = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            label = { Text("Prompt (optional)") },
                            placeholder = { Text("e.g., Summarize this document, extract key points, find action items...") }
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showDocumentPromptDialog = false
                        val prompt = pendingDocumentPrompt
                        pendingDocumentUri = null
                        pendingDocumentPrompt = ""
                        viewModel.attachDocumentUri(uri = uri, prompt = prompt)
                    }) { Text("Attach") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showDocumentPromptDialog = false
                        pendingDocumentUri = null
                        pendingDocumentPrompt = ""
                    }) { Text("Cancel") }
                }
            )
        }
    }
}
