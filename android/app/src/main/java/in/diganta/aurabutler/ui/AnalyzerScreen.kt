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

// Analyzer screen and its action grid.
// Split out of AuraApp.kt in Phase 9. Same package; internal visibility lets the other screens use it.

@Composable
internal fun AnalyzerScreen(
    state: AuraUiState,
    onPrompt: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onClearHistory: () -> Unit
) {
    LaunchedEffect(Unit) { onRefresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PageHeading(
                title = "Unified Analyzer",
                subtitle = "Private notification triage, screen and image understanding, detailed news, research and temporal memory."
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (state.notificationAccessGranted) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        if (state.notificationAccessGranted) {
                            "Notification access granted"
                        } else {
                            "Notification access required"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (state.notificationAccessGranted) {
                            "${state.notificationVaultCount} encrypted notification preview" +
                                if (state.notificationVaultCount == 1) {
                                    " is stored on this phone."
                                } else {
                                    "s are stored on this phone."
                                }
                        } else {
                            "Android must grant AURA access before it can read future WhatsApp, mail, Slack, Jira and other notification previews."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationAccess,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.notificationAccessGranted) {
                                "Review notification access"
                            } else {
                                "Grant notification access"
                            }
                        )
                    }
                }
            }
        }

        item { SectionTitle("Messages, mail and notifications", Icons.Rounded.Notifications) }
        item {
            AnalyzerActionGrid(
                actions = listOf(
                    Triple(
                        "Important",
                        Icons.Rounded.NotificationsActive,
                        "Read my important notifications in detail."
                    ),
                    Triple(
                        "WhatsApp",
                        Icons.Rounded.Sms,
                        "Summarize my WhatsApp messages in detail."
                    ),
                    Triple(
                        "Mail",
                        Icons.Rounded.Article,
                        "Summarize my mail notifications in detail."
                    ),
                    Triple(
                        "All digest",
                        Icons.Rounded.Analytics,
                        "Give me a detailed notification digest."
                    )
                ),
                onPrompt = onPrompt
            )
        }

        item { SectionTitle("Screen, image and music", Icons.Rounded.ImageSearch) }
        item {
            AnalyzerActionGrid(
                actions = listOf(
                    Triple(
                        "Analyze screen",
                        Icons.Rounded.ScreenSearchDesktop,
                        "Analyze this screen."
                    ),
                    Triple(
                        "Analyze image",
                        Icons.Rounded.ImageSearch,
                        "Choose an image and analyze it."
                    ),
                    Triple(
                        "Save screenshot",
                        Icons.Rounded.ScreenSearchDesktop,
                        "Take a screenshot."
                    ),
                    Triple(
                        "Translate screen",
                        Icons.Rounded.Language,
                        "Translate the text on screen to English."
                    ),
                    Triple(
                        "Summarize document",
                        Icons.Rounded.Article,
                        "Summarize the document on screen."
                    ),
                    Triple(
                        "Identify song",
                        Icons.Rounded.MusicNote,
                        "Identify this song."
                    )
                ),
                onPrompt = onPrompt
            )
        }

        item { SectionTitle("Current information", Icons.Rounded.Language) }
        item {
            AnalyzerActionGrid(
                actions = listOf(
                    Triple(
                        "Detailed news",
                        Icons.Rounded.Article,
                        "Tell me today's important news in detail with sources."
                    ),
                    Triple(
                        "Technology",
                        Icons.Rounded.Language,
                        "Give me detailed technology news with sources."
                    ),
                    Triple(
                        "Research",
                        Icons.Rounded.Analytics,
                        "Deep research today's most important AI developments."
                    )
                ),
                onPrompt = onPrompt
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Privacy boundaries", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Notification previews are encrypted locally. Cloud summaries are optional and redact secret-like text. Screen and image analysis always requires an explicit selection or Android screen-sharing approval. AURA does not silently record the screen or camera.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.History, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Refresh Analyzer status")
            }
        }
        item {
            TextButton(
                onClick = onClearHistory,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Delete encrypted notification history")
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
internal fun AnalyzerActionGrid(
    actions: List<Triple<String, ImageVector, String>>,
    onPrompt: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(2).forEach { rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowActions.forEach { (label, icon, prompt) ->
                    OutlinedButton(
                        onClick = { onPrompt(prompt) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(icon, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(label, maxLines = 1)
                    }
                }
                if (rowActions.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
