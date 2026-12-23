package `in`.diganta.aurabutler.callassistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import `in`.diganta.aurabutler.MainActivity
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.ui.components.AuraSection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.ArrowBack
import `in`.diganta.aurabutler.callassistant.CallAssistantConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallAssistantScreen(
    settings: ButlerSettings,
    onSave: (ButlerSettings) -> Unit,
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit,
    onStartOutboundBooking: (`in`.diganta.aurabutler.callassistant.CallAssistantOutboundPromptBuilder.BookingDetails) -> Unit,
    onReportSelected: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember(settings) { mutableStateOf(settings) }
    var assistantEnabled by remember { mutableStateOf(settings.callAssistant.enabled) }
    var showingBookingForm by remember { mutableStateOf(false) }
    var reports by remember { mutableStateOf(listOf<CallReportFile>()) }
    var selectedReport by remember { mutableStateOf<CallReportFile?>(null) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var pendingOutboundBooking by remember {
        mutableStateOf<`in`.diganta.aurabutler.callassistant.CallAssistantOutboundPromptBuilder.BookingDetails?>(null)
    }

    val callSettings = draft.callAssistant
    var ringDelay by remember { mutableIntStateOf(callSettings.ringDelaySeconds) }
    var recordingEnabled by remember { mutableStateOf(callSettings.recordingEnabled) }
    var disclosureNotice by remember { mutableStateOf(callSettings.disclosureNotice) }
    var greeting by remember { mutableStateOf(callSettings.greeting) }
    var ownerTitle by remember { mutableStateOf(callSettings.ownerTitle) }
    var takeOverEnabled by remember { mutableStateOf(callSettings.takeOverEnabled) }

    var permissionsGranted by remember { mutableStateOf(false) }

    fun refreshPermissionState() {
        permissionsGranted = listOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.RECORD_AUDIO
        ).all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    LaunchedEffect(Unit) { refreshPermissionState() }

    val callPhoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPermissionState()
        val pending = pendingOutboundBooking
        pendingOutboundBooking = null
        if (granted && pending != null) {
            onStartOutboundBooking(pending)
        } else if (!granted) {
            Toast.makeText(context, "Phone permission was not granted. AURA did not place the call.", Toast.LENGTH_LONG).show()
        }
    }
    val outboundCallPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        refreshPermissionState()
        val pending = pendingOutboundBooking
        pendingOutboundBooking = null
        val granted = pending != null &&
            (results[Manifest.permission.CALL_PHONE] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) &&
            (results[Manifest.permission.READ_PHONE_STATE] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) &&
            (results[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        if (granted && pending != null) {
            onStartOutboundBooking(pending)
        } else if (pending != null) {
            Toast.makeText(
                context,
                "AURA needs Phone, Phone state, and Microphone permissions to attempt an AI booking call. No call was placed.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun requestOutboundCallPermissions(details: `in`.diganta.aurabutler.callassistant.CallAssistantOutboundPromptBuilder.BookingDetails) {
        val required = listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.RECORD_AUDIO
        )
        val missing = required.filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            onStartOutboundBooking(details)
        } else {
            pendingOutboundBooking = details
            outboundCallPermissionsLauncher.launch(missing.toTypedArray())
        }
    }

    val answerPhoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPermissionState()
        if (!granted) Toast.makeText(context, "Answer phone calls permission is required for auto-answer attempts.", Toast.LENGTH_SHORT).show()
    }
    val recordAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPermissionState()
        if (!granted) Toast.makeText(context, "Microphone permission was not granted.", Toast.LENGTH_SHORT).show()
    }
    val readPhoneStateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPermissionState()
        if (!granted) Toast.makeText(context, "Phone state permission is required to detect ringing calls.", Toast.LENGTH_SHORT).show()
    }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPermissionState()
        if (!granted) Toast.makeText(context, "Contacts permission was not granted.", Toast.LENGTH_SHORT).show()
    }

    val allPermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshPermissionState()
    }

    fun requestMissingPermissions() {
        val missing = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) missing += Manifest.permission.READ_PHONE_STATE
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) missing += Manifest.permission.ANSWER_PHONE_CALLS
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) missing += Manifest.permission.CALL_PHONE
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) missing += Manifest.permission.RECORD_AUDIO
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) missing += Manifest.permission.READ_CONTACTS
        if (missing.isNotEmpty()) {
            allPermissionsLauncher.launch(missing.toTypedArray())
        }
    }

    fun loadReports() {
        scope.launch {
            val dir = context.getExternalFilesDir(null) ?: context.cacheDir
            val files = dir.listFiles()
                ?.filter { it.name.startsWith("call_report_") && it.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            val reportFiles = files.map { file ->
                val json = try {
                    val text = java.io.BufferedReader(java.io.FileReader(file)).use { it.readText() }
                    org.json.JSONObject(text)
                } catch (e: Exception) { null }
                CallReportFile(
                    file = file,
                    id = json?.optString("id", file.name) ?: file.name,
                    callerName = json?.optString("callerName"),
                    phoneNumber = json?.optString("phoneNumber"),
                    callType = json?.optString("callType", "UNKNOWN") ?: "UNKNOWN",
                    startedAtEpochMs = json?.optLong("startedAtEpochMs", 0L) ?: 0L,
                    endedAtEpochMs = json?.optLong("endedAtEpochMs", 0L) ?: 0L,
                    durationSeconds = json?.optLong("durationSeconds", 0L) ?: 0L,
                    detectedLanguage = json?.optString("detectedLanguage"),
                    purpose = json?.optString("purpose"),
                    transcript = json?.optString("transcript"),
                    audioPath = json?.optString("audioPath"),
                    bookingConfirmed = json?.optBoolean("bookingConfirmed", false) ?: false
                )
            }
            reports = reportFiles
        }
    }

    LaunchedEffect(Unit) { loadReports() }

    fun saveDraft() {
        if (assistantEnabled && !permissionsGranted) {
            requestMissingPermissions()
            Toast.makeText(
                context,
                "Grant Phone state, Answer phone calls, and Microphone permissions, then save again.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val updated = draft.copy(
            callAssistant = callSettings.copy(
                enabled = assistantEnabled,
                ringDelaySeconds = ringDelay.coerceIn(
                    CallAssistantConfig.MIN_RING_DELAY_SECONDS,
                    CallAssistantConfig.MAX_RING_DELAY_SECONDS
                ),
                recordingEnabled = recordingEnabled,
                disclosureNotice = disclosureNotice,
                greeting = greeting,
                ownerTitle = ownerTitle,
                takeOverEnabled = takeOverEnabled
            )
        )
        draft = updated
        onSave(updated)
        if (assistantEnabled) onStartAssistant() else onStopAssistant()
        Toast.makeText(context, "Call Assistant settings saved.", Toast.LENGTH_SHORT).show()
    }

    fun stopAudio() {
        audioPlayer?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        audioPlayer = null
    }

    fun playReportAudio(report: CallReportFile) {
        stopAudio()
        val path = report.audioPath ?: return
        val player = MediaPlayer().apply {
            setOnCompletionListener { stopAudio() }
            setOnErrorListener { _, _, _ -> stopAudio(); true }
        }
        try {
            player.setDataSource(path)
            player.prepareAsync()
            audioPlayer = player
        } catch (e: Exception) {
            stopAudio()
            Toast.makeText(context, "Could not open recording: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopAudio() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        TopAppBar(
            title = { Text("Call Assistant") },
            navigationIcon = {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    androidx.compose.material3.Text(
                        text = "Back",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        )
        Spacer(Modifier.height(8.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = assistantEnabled,
                        onCheckedChange = { assistantEnabled = it }
                    )
                    Column {
                        Text("Missed-call assistant (experimental)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (assistantEnabled) "Attempts to answer unanswered calls after ${ringDelay}s. AURA may not be able to hear the caller or hold a live AI conversation."
                            else "Disabled. Your existing Phone app handles every call normally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (!permissionsGranted) {
                        OutlinedButton(onClick = ::requestMissingPermissions) {
                            Text("Grant permissions")
                        }
                    }
                }
                Text(
                    "Your regular Phone app remains the default and rings first. If you answer, AURA steps aside. If AURA answers after the delay, Android may block an ordinary app from capturing the two-way SIM-call audio; therefore AURA cannot promise that it can hear the caller, converse with them, or record the full call. Test this on your phone before relying on it for important calls. AURA never asks to become your default dialer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Auto-answer ring delay", fontWeight = FontWeight.SemiBold)
                Text(
                    "AURA waits this long after a call starts ringing before answering. Cancelled if you answer, reject, or the caller hangs up first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = ringDelay.toFloat(),
                    onValueChange = { ringDelay = it.toInt() },
                    valueRange = (CallAssistantConfig.MIN_RING_DELAY_SECONDS.toFloat())..(CallAssistantConfig.MAX_RING_DELAY_SECONDS.toFloat()),
                    steps = (CallAssistantConfig.MAX_RING_DELAY_SECONDS - CallAssistantConfig.MIN_RING_DELAY_SECONDS).toInt()
                )
                Text("${ringDelay} seconds", style = MaterialTheme.typography.labelMedium)
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Language priority", fontWeight = FontWeight.SemiBold)
                Text(
                    "When usable caller audio is available, AURA attempts to detect Bengali, Hindi, or English and reply in that language.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("bn" to "Bengali", "hi" to "Hindi", "en" to "English").forEach { (code, label) ->
                        val selected = callSettings.languagePriority.split(",").firstOrNull() == code
                        AssistChip(
                            onClick = {
                                val priorities = callSettings.languagePriority.split(",").toMutableSet()
                                if (selected) priorities.remove(code) else priorities.add(code)
                                draft = draft.copy(callAssistant = callSettings.copy(languagePriority = priorities.joinToString(",")))
                            },
                            label = { Text(if (selected) "✓ $label" else label) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = recordingEnabled,
                        onCheckedChange = { recordingEnabled = it }
                    )
                    Column {
                        Text("Record calls locally", fontWeight = FontWeight.SemiBold)
                        Text("Records microphone input when available. Android may block cellular call audio; obtain caller consent before recording.", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.weight(1f))
                    Switch(checked = disclosureNotice, onCheckedChange = { disclosureNotice = it })
                }
                Text("Optional polite disclosure notice before AURA speaks.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(12.dp))

        // The spoken-greeting setting belongs to ASSIST_SPEAK, which is out of scope
        // for Phase 0. Hide it until ASSIST_SPEAK is requested.
        if (draft.callAssistant.callMode == "ASSIST_SPEAK") {
            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Opening greeting", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = greeting,
                        onValueChange = { greeting = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Greeting spoken when AURA answers") },
                        singleLine = false,
                        maxLines = 3
                    )
                    OutlinedTextField(
                        value = ownerTitle,
                        onValueChange = { ownerTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Owner form of address (e.g. sir)") },
                        singleLine = true
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = takeOverEnabled,
                        onCheckedChange = { takeOverEnabled = it }
                    )
                    Column {
                        Text("Allow 'Take Over Call'", fontWeight = FontWeight.SemiBold)
                        Text("During a live call you can mute AURA and take full control through the notification.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        AuraSection(
            title = "Permissions",
            description = "AURA requests only the permissions needed for selected call features; it does not replace your default Phone app."
        ) {
            permissionRow(
                label = "Phone state",
                detail = "Detect ringing calls",
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
                onRequest = { readPhoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE) }
            )
            permissionRow(
                label = "Answer phone calls",
                detail = "Auto-answer ringing calls",
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED,
                onRequest = { answerPhoneLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS) }
            )
            permissionRow(
                label = "Make calls",
                detail = "Start a SIM booking call with the AURA assistant bridge",
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED,
                onRequest = { callPhoneLauncher.launch(Manifest.permission.CALL_PHONE) }
            )
            permissionRow(
                label = "Microphone",
                detail = "Microphone input; cellular audio is not guaranteed",
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                onRequest = { recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            )
            permissionRow(
                label = "Contacts",
                detail = "Match caller names",
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED,
                onRequest = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
            )
        }

        Spacer(Modifier.height(12.dp))

        if (showingBookingForm) {
            BookingCallForm(
                onConfirm = { details ->
                    requestOutboundCallPermissions(details)
                    showingBookingForm = false
                },
                onCancel = { showingBookingForm = false }
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showingBookingForm = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Prepare booking call")
                }
                OutlinedButton(onClick = ::saveDraft) { Text("Save settings") }
            }
        }

        Spacer(Modifier.height(12.dp))

        AuraSection(
            title = "Call Reports",
            description = "Post-call summaries, transcripts, and recordings."
        ) {
            if (reports.isEmpty()) {
                Text("No call reports yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reports.forEach { report ->
                        Card(modifier = Modifier.fillMaxWidth().clickable { selectedReport = report }) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(report.callerName ?: report.phoneNumber ?: "Unknown", fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.width(8.dp))
                                    Text(report.formattedTime(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.weight(1f))
                                    Text(report.callType.replace("_", " ").capitalize(), style = MaterialTheme.typography.labelSmall)
                                }
                                Text(report.purpose ?: "No summary", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    report.detectedLanguage?.let {
                                        Text(it.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("${report.durationSeconds}s", style = MaterialTheme.typography.labelSmall)
                                    if (report.audioPath != null) {
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = { playReportAudio(report) }) {
                                            Text("Play")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun permissionRow(
    label: String,
    detail: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(if (granted) "Granted" else "Not granted", style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Text("✓", color = androidx.compose.ui.graphics.Color.Green)
        } else {
            OutlinedButton(onClick = onRequest) { Text("Grant") }
        }
    }
}

data class CallReportFile(
    val file: java.io.File,
    val id: String,
    val callerName: String?,
    val phoneNumber: String?,
    val callType: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val durationSeconds: Long,
    val detectedLanguage: String?,
    val purpose: String?,
    val transcript: String?,
    val audioPath: String?,
    val bookingConfirmed: Boolean
) {
    fun formattedTime(): String {
        val df = java.text.SimpleDateFormat("MMM dd, HH:mm", java.util.Locale.getDefault())
        return df.format(java.util.Date(startedAtEpochMs))
    }
}

@Composable
private fun BookingCallForm(
    onConfirm: (`in`.diganta.aurabutler.callassistant.CallAssistantOutboundPromptBuilder.BookingDetails) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var recipientName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("appointment") }
    var preferredDateTime by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("en") }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Make Booking / Appointment Call", fontWeight = FontWeight.SemiBold)
            Text("AURA will place this SIM call using your existing Phone app and attempt the conversation through speakerphone and microphone. Android, Vivo, or carrier audio routing may prevent the AI bridge from hearing or speaking reliably. AURA will identify itself as an AI assistant and will not claim the appointment is confirmed unless the other person clearly confirms it. Your carrier may charge its normal call rate.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = recipientName, onValueChange = { recipientName = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Recipient name") }, singleLine = true
            )
            OutlinedTextField(
                value = phoneNumber, onValueChange = { phoneNumber = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Phone number") }, singleLine = true
            )
            OutlinedTextField(
                value = purpose, onValueChange = { purpose = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Purpose (e.g. doctor appointment)") }, singleLine = true
            )
            OutlinedTextField(
                value = preferredDateTime, onValueChange = { preferredDateTime = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Preferred date/time") }, singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "English", "hi" to "Hindi", "bn" to "Bengali").forEach { (code, label) ->
                    AssistChip(
                        onClick = { language = code },
                        label = { Text(if (language == code) "✓ $label" else label) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val number = phoneNumber.filter { it.isDigit() || it == '+' }
                        if (number.count { it.isDigit() } < 5) {
                            android.widget.Toast.makeText(context, "Enter a valid phone number.", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            onConfirm(
                                `in`.diganta.aurabutler.callassistant.CallAssistantOutboundPromptBuilder.BookingDetails(
                                    recipientName = recipientName.takeIf { it.isNotBlank() },
                                    phoneNumber = number,
                                    purpose = purpose,
                                    preferredDateTime = preferredDateTime.takeIf { it.isNotBlank() },
                                    language = language
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Start SIM call with AURA")
                }
            }
        }
    }
}
