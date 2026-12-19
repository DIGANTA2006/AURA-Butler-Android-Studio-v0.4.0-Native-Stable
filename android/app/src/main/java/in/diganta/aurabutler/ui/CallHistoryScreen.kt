package `in`.diganta.aurabutler.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import `in`.diganta.aurabutler.telephony.AuraCallHistoryRecord
import `in`.diganta.aurabutler.telephony.EncryptedCallHistoryStore
import `in`.diganta.aurabutler.telephony.LocalCallAssistant
import `in`.diganta.aurabutler.telephony.MissedCallDetector
import `in`.diganta.aurabutler.ui.glass.GlassSurface
import `in`.diganta.aurabutler.ui.theme.AuraColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var records by remember { mutableStateOf<List<AuraCallHistoryRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedRecord by remember { mutableStateOf<AuraCallHistoryRecord?>(null) }
    var playingAudio by remember { mutableStateOf<String?>(null) }

    // Load call history on start
    fun loadHistory() {
        loading = true
        scope.launch(Dispatchers.IO) {
            val store = EncryptedCallHistoryStore(context)
            val all = store.recent(200)
            records = all
            loading = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        loadHistory()
    }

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

            // Call list
            if (loading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else if (records.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text("No calls yet", style = MaterialTheme.typography.titleMedium)
                        Text("Missed, answered, and AI-handled calls appear here",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(records) { record ->
                        CallHistoryCard(
                            record = record,
                            onTap = { selectedRecord = record },
                            onCallBack = { callBack(record) },
                            onPlayAudio = { playAudio(record) },
                            onDelete = { deleteRecord(record) }
                        )
                    }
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
            Row {
                record.audioPath?.let {
                    OutlinedButton(onClick = onPlayAudio, modifier = Modifier.width(40.dp)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                OutlinedButton(onClick = onCallBack, modifier = Modifier.width(40.dp)) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(20.dp))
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

fun callBack(record: AuraCallHistoryRecord) {
    // Implement call back logic
}

fun playAudio(record: AuraCallHistoryRecord) {
    // Implement audio playback
}

fun deleteRecord(record: AuraCallHistoryRecord) {
    // Implement delete
}