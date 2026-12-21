package `in`.diganta.aurabutler.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.media.MediaPlayer
import android.widget.Toast
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import `in`.diganta.aurabutler.telephony.AuraCallHistoryRecord
import `in`.diganta.aurabutler.telephony.AuraCallRegistry
import `in`.diganta.aurabutler.telephony.EncryptedCallHistoryStore
import `in`.diganta.aurabutler.telephony.MissedCallDetector
import `in`.diganta.aurabutler.ui.glass.GlassSurface
import `in`.diganta.aurabutler.ui.theme.AuraColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    onBack: () -> Unit,
    initialDialNumber: String = "",
    onInitialDialNumberHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var records by remember { mutableStateOf<List<AuraCallHistoryRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedRecord by remember { mutableStateOf<AuraCallHistoryRecord?>(null) }
    var playingAudio by remember { mutableStateOf<String?>(null) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var dialNumber by remember { mutableStateOf(initialDialNumber) }
    val audioPlayer = remember { mutableStateOf<MediaPlayer?>(null) }
    val liveCalls by AuraCallRegistry.snapshots.collectAsState()
    var pendingSimCall by remember { mutableStateOf<String?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val number = pendingSimCall
        pendingSimCall = null
        if (granted && !number.isNullOrBlank()) {
            runCatching {
                context.getSystemService(TelecomManager::class.java)
                    ?.placeCall(Uri.fromParts("tel", number, null), Bundle())
                    ?: throw IllegalStateException("Android Telecom is unavailable.")
            }.onFailure {
                Toast.makeText(context, "Could not place SIM call: ${it.message ?: "Telecom error"}", Toast.LENGTH_LONG).show()
            }
        } else if (!granted) {
            Toast.makeText(context, "Phone permission was not granted.", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopAudioPlayback() {
        val player = audioPlayer.value
        audioPlayer.value = null
        playingAudio = null
        if (player != null) {
            runCatching { player.setOnCompletionListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }

    fun playAudio(record: AuraCallHistoryRecord) {
        val audioPath = record.audioPath?.trim()?.takeIf(String::isNotBlank)
        if (audioPath == null) {
            Toast.makeText(context, "No recording is attached to this call.", Toast.LENGTH_SHORT).show()
            return
        }
        stopAudioPlayback()
        val player = MediaPlayer()
        audioPlayer.value = player
        player.setOnPreparedListener { prepared ->
            try {
                prepared.start()
                playingAudio = record.id
            } catch (error: Exception) {
                audioPlayer.value = null
                playingAudio = null
                runCatching { prepared.release() }
                Toast.makeText(context, "Playback failed: ${error.message ?: "unknown audio error"}", Toast.LENGTH_LONG).show()
            }
        }
        player.setOnCompletionListener { completed ->
            if (audioPlayer.value === completed) {
                audioPlayer.value = null
                playingAudio = null
            }
            runCatching { completed.release() }
        }
        player.setOnErrorListener { failed, _, _ ->
            if (audioPlayer.value === failed) {
                audioPlayer.value = null
                playingAudio = null
            }
            runCatching { failed.release() }
            Toast.makeText(context, "This call recording could not be played.", Toast.LENGTH_LONG).show()
            true
        }
        try {
            if (audioPath.startsWith("content://") || audioPath.startsWith("file://")) {
                player.setDataSource(context, Uri.parse(audioPath))
            } else {
                player.setDataSource(audioPath)
            }
            player.prepareAsync()
        } catch (error: Exception) {
            audioPlayer.value = null
            playingAudio = null
            runCatching { player.release() }
            Toast.makeText(context, "Could not open recording: ${error.message ?: "invalid audio file"}", Toast.LENGTH_LONG).show()
        }
    }

    fun placeSimCall(rawNumber: String) {
        val number = rawNumber.trim().filter { it.isDigit() || it in "+*#" }
        if (number.count(Char::isDigit) < 5) {
            Toast.makeText(context, "Enter a valid phone number.", Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingSimCall = number
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
            return
        }
        runCatching {
            context.getSystemService(TelecomManager::class.java)
                ?.placeCall(Uri.fromParts("tel", number, null), Bundle())
                ?: throw IllegalStateException("Android Telecom is unavailable.")
        }.onFailure {
            Toast.makeText(context, "Could not place SIM call: ${it.message ?: "Telecom error"}", Toast.LENGTH_LONG).show()
        }
    }

    fun callBack(record: AuraCallHistoryRecord) {
        placeSimCall(record.phoneNumber.orEmpty())
    }

    fun deleteRecord(record: AuraCallHistoryRecord) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    EncryptedCallHistoryStore(context).delete(record.id)
                }
                records = records.filterNot { it.id == record.id }
                if (selectedRecord?.id == record.id) selectedRecord = null
                if (playingAudio == record.id) stopAudioPlayback()
                Toast.makeText(context, "Call record deleted.", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                Toast.makeText(context, "Delete failed: ${error.message ?: "encrypted history unavailable"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun loadHistory() {
        loading = true
        historyError = null
        scope.launch {
            try {
                records = withContext(Dispatchers.IO) {
                    EncryptedCallHistoryStore(context).recent(100)
                }
            } catch (error: Exception) {
                historyError = error.message ?: "Encrypted call history is unavailable."
            } finally {
                loading = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            audioPlayer.value?.let { runCatching { it.release() } }
            audioPlayer.value = null
        }
    }

    LaunchedEffect(initialDialNumber) {
        if (initialDialNumber.isNotBlank()) {
            dialNumber = initialDialNumber.filter { it.isDigit() || it in "+*#" }.take(32)
            onInitialDialNumberHandled()
        }
    }

    LaunchedEffect(Unit) { loadHistory() }

    // Header stats
    val missedCount = records.count { it.transport == "SIM_MISSED" }
    val answeredCount = records.count { it.transport == "SIM_ANSWERED" }
    val aiCount = records.count { it.transport == "LOCAL_AI_ASSISTANT" }
    val voipCount = records.count { it.transport == "AURA_VOIP" }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Top
        ) {
            // Top App Bar
            TopAppBar(
                title = { Text("Call History", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )

            // Stats row
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = AuraColors.PrimaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatChip("Missed", missedCount, Icons.Default.CallMissed, Color.Red)
                    StatChip("Answered", answeredCount, Icons.Default.CallReceived, Color.Green)
                    StatChip("AI Handled", aiCount, Icons.Default.Mic, AuraColors.Accent)
                    StatChip("VoIP", voipCount, Icons.Default.Call, MaterialTheme.colorScheme.primary)
                }
            }

            // Live SIM calls stay inside AURA's main Calls tab.
            if (loading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Place a SIM call in AURA", fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = dialNumber,
                                    onValueChange = { dialNumber = it.filter { char -> char.isDigit() || char in "+*#" }.take(32) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Phone number") }
                                )
                                listOf(
                                    listOf("1", "2", "3"),
                                    listOf("4", "5", "6"),
                                    listOf("7", "8", "9"),
                                    listOf("*", "0", "#")
                                ).forEach { keyRow ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        keyRow.forEach { key ->
                                            OutlinedButton(
                                                onClick = {
                                                    if (dialNumber.length < 32) dialNumber += key
                                                },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(key)
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        onClick = { dialNumber = "" },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Clear") }
                                    TextButton(
                                        onClick = { dialNumber = dialNumber.dropLast(1) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Backspace") }
                                }
                                Button(
                                    onClick = { placeSimCall(dialNumber) },
                                    enabled = dialNumber.count(Char::isDigit) >= 5,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Place SIM call")
                                }
                            }
                        }
                    }

                    if (liveCalls.isNotEmpty()) {
                        item {
                            Text("Live calls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        items(liveCalls, key = { "live-${it.id}" }) { call ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        if (call.isRinging && call.incoming) "Incoming SIM call" else "SIM call",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(call.phoneNumber ?: "Unknown caller")
                                    Text(call.stateLabel, style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (call.isRinging && call.incoming) {
                                            Button(onClick = { AuraCallRegistry.answer(call.id) }) { Text("Answer") }
                                            OutlinedButton(onClick = { AuraCallRegistry.reject(call.id) }) { Text("Decline") }
                                        } else {
                                            if (call.isActive && call.canHold) {
                                                OutlinedButton(onClick = { AuraCallRegistry.hold(call.id) }) { Text("Hold") }
                                            }
                                            if (call.isHolding) {
                                                OutlinedButton(onClick = { AuraCallRegistry.unhold(call.id) }) { Text("Resume") }
                                            }
                                            Button(onClick = { AuraCallRegistry.disconnect(call.id) }) { Text("End call") }
                                        }
                                    }
                                    Text(
                                        "Android lets AURA control SIM call state, but does not provide cellular call audio to ordinary apps. AI voice conversation is unavailable on this SIM-call path.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (records.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(8.dp))
                                    if (historyError != null) {
                                        Text("Call history is unavailable", style = MaterialTheme.typography.titleMedium)
                                        Text(historyError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    } else {
                                        Text("No previous calls", style = MaterialTheme.typography.titleMedium)
                                        Text("Incoming and outgoing SIM calls and AURA VoIP sessions appear here.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Text("Recent calls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        items(records, key = { it.id }) { record ->
                            CallHistoryCard(
                                record = record,
                                onTap = { selectedRecord = record },
                                onCallBack = { callBack(record) },
                                onPlayAudio = {
                                    if (playingAudio == record.id) stopAudioPlayback() else playAudio(record)
                                },
                                isPlaying = playingAudio == record.id,
                                onDelete = { deleteRecord(record) }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(96.dp)) }
                }
            }
        }
    }

    // Detail dialog
    selectedRecord?.let { record ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { selectedRecord = null },
            title = { Text(record.contactName ?: record.phoneNumber ?: "Unknown") },
            text = {
                Column(modifier = Modifier.padding(16.dp).width(300.dp)) {
                    DetailRow("Number", record.phoneNumber ?: "Unknown")
                    DetailRow("Type", transportLabel(record.transport))
                    DetailRow("Time", formatDate(record.startedAtEpochMs))
                    DetailRow("Duration", formatDuration(record))
                    DetailRow("Language", record.languageTag?.uppercase() ?: "N/A")

                    record.transcript?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("Transcript", fontWeight = FontWeight.Bold, color = AuraColors.Accent)
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }

                    record.summary?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("AI Summary", fontWeight = FontWeight.Bold, color = AuraColors.Accent)
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }

                    record.audioPath?.let {
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Text("Recording available", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = { playAudio(record) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("Play")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedRecord = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = { selectedRecord = null }) { Text("Back") }
            }
        )
    }
}

@Composable
fun StatChip(label: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text("$count", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CallHistoryCard(
    record: AuraCallHistoryRecord,
    onTap: () -> Unit,
    onCallBack: () -> Unit,
    onPlayAudio: () -> Unit,
    isPlaying: Boolean,
    onDelete: () -> Unit
) {
    val isMissed = record.transport == "SIM_MISSED"
    val isAI = record.transport == "LOCAL_AI_ASSISTANT"
    val isVoip = record.transport == "AURA_VOIP"

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTap() }
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Call type icon
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isMissed -> Icon(Icons.Default.CallMissed, contentDescription = null, tint = Color.Red)
                    isAI -> Icon(Icons.Default.Mic, contentDescription = null, tint = AuraColors.Accent)
                    isVoip -> Icon(Icons.Default.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    else -> Icon(Icons.Default.CallReceived, contentDescription = null, tint = Color.Green)
                }
            }

            Spacer(Modifier.width(12.dp))

            // Main info
            Column(modifier = Modifier.weight(1f)) {
                Row {
                    Text(
                        record.contactName ?: record.phoneNumber ?: "Unknown",
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        formatTime(record.startedAtEpochMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    record.summary ?: "No summary",
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    transportBadge(record.transport)
                    record.languageTag?.let { lang ->
                        Spacer(Modifier.width(8.dp))
                        Text(lang.uppercase(Locale.ROOT), style = MaterialTheme.typography.labelSmall, color = AuraColors.Accent)
                    }
                }
            }

            // Action buttons
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!record.audioPath.isNullOrBlank()) {
                    IconButton(onClick = onPlayAudio) {
                        Icon(
                            if (isPlaying) Icons.Default.CallEnd else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Stop recording" else "Play recording"
                        )
                    }
                }
                IconButton(onClick = onCallBack, enabled = !record.phoneNumber.isNullOrBlank()) {
                    Icon(Icons.Default.Call, contentDescription = "Call back")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete call record")
                }
            }
        }
    }
}

@Composable
fun transportLabel(transport: String): String = when (transport) {
    "SIM_MISSED" -> "Missed"
    "SIM_ANSWERED" -> "Answered"
    "SIM_ENDED" -> "Ended"
    "LOCAL_AI_ASSISTANT" -> "AI Assistant"
    "AURA_VOIP" -> "VoIP"
    "CALL_SCREENING" -> "Screened"
    else -> transport
}

@Composable
fun transportBadge(transport: String) {
    val (text, color) = when (transport) {
        "SIM_MISSED" -> "Missed" to Color.Red
        "SIM_ANSWERED" -> "Answered" to Color.Green
        "LOCAL_AI_ASSISTANT" -> "AI" to AuraColors.Accent
        "AURA_VOIP" -> "VoIP" to MaterialTheme.colorScheme.primary
        else -> transport to MaterialTheme.colorScheme.primary
    }
    // Use a custom badge instead of Chip (which has private constructor)
    Box(
        modifier = Modifier
            .padding(4.dp)
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 10.sp, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("$label: ", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun formatDate(epochMs: Long): String = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(epochMs))

fun formatCallTime(epochMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

fun formatDuration(record: AuraCallHistoryRecord): String {
    val connected = record.connectedAtEpochMs ?: 0L
    val ended = record.endedAtEpochMs
    if (connected > 0 && ended > connected) {
        val secs = (ended - connected) / 1000
        val mins = secs / 60
        val remSecs = secs % 60
        return "${mins}m ${remSecs}s"
    }
    return "N/A"
}
