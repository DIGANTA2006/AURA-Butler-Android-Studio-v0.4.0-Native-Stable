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
import `in`.diganta.aurabutler.ui.glass.GlassSurface
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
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
import `in`.diganta.aurabutler.ui.components.*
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

// Butler chat screen: messages, composer, approvals and suggestions.
// Refactored with AuraDesignSystem tokens and AuraComponents in Phase 3.

@Composable
internal fun ButlerScreen(
    state: AuraUiState,
    onInput: (String) -> Unit,
    onSend: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onAttach: () -> Unit,
    onApprove: (ButlerAction) -> Unit,
    onReject: (ButlerAction) -> Unit,
    onAcceptSuggestion: (String) -> Unit,
    onDismissSuggestion: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val totalItems = state.messages.size + state.pendingActions.size +
        state.proactiveSuggestions.size + if (state.isBusy) 1 else 0
    val streamingScrollBucket = state.streamingPreview.length / 96

    LaunchedEffect(totalItems) {
        if (totalItems <= 0 || listState.isScrollInProgress) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val nearBottom = totalItems <= 2 || lastVisible >= (totalItems - 3).coerceAtLeast(0)
        if (nearBottom) listState.animateScrollToItem(totalItems - 1)
    }

    LaunchedEffect(streamingScrollBucket) {
        if (!state.isBusy || totalItems <= 0 || listState.isScrollInProgress) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val nearBottom = lastVisible >= (totalItems - 3).coerceAtLeast(0)
        if (nearBottom) {
            listState.scrollToItem(totalItems - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                QuickChip(
                    "Weather",
                    Icons.Rounded.Language
                ) { onQuickPrompt("Tell me the weather at home.") }
            }
            item {
                QuickChip(
                    "Latest news",
                    Icons.Rounded.Language
                ) { onQuickPrompt("Tell me the latest India headlines.") }
            }
            item {
                QuickChip(
                    "Phone status",
                    Icons.Rounded.Memory
                ) { onQuickPrompt("Tell me my phone status.") }
            }
            item {
                QuickChip(
                    "Calculator",
                    Icons.Rounded.AutoAwesome
                ) { onQuickPrompt("Calculate (12 + 8) * 3.") }
            }
            item {
                QuickChip(
                    "Plan my day",
                    Icons.Rounded.Schedule
                ) { onQuickPrompt("Please plan my day and ask only for the missing details.") }
            }
            item {
                QuickChip(
                    "Execute a plan",
                    Icons.Rounded.Schedule
                ) { onQuickPrompt("plan and execute: Organize my day, identify the most important tasks, and ask for approval before any device or external action.") }
            }
            item {
                QuickChip(
                    "Order food",
                    Icons.Rounded.Fastfood
                ) { onQuickPrompt("Help me choose and order food for dinner.") }
            }
            item {
                QuickChip(
                    "Book travel",
                    Icons.Rounded.Train
                ) { onQuickPrompt("Help me book a ticket. Ask for route and date.") }
            }
            item {
                QuickChip(
                    "Remind me",
                    Icons.Rounded.AddAlert
                ) { onQuickPrompt("Create a reminder for me. Ask what and when.") }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.messages, key = { it.id }) { message ->
                ChatBubble(message)
            }
            items(state.proactiveSuggestions, key = { it.id }) { suggestion ->
                ProactiveSuggestionCard(
                    suggestion = suggestion,
                    onAccept = { onAcceptSuggestion(suggestion.id) },
                    onDismiss = { onDismissSuggestion(suggestion.id) }
                )
            }
            items(state.pendingActions, key = { it.id }) { action ->
                ActionApprovalCard(
                    action = action,
                    onApprove = { onApprove(action) },
                    onReject = { onReject(action) }
                )
            }
            if (state.isBusy) {
                item { ThinkingBubble(state.streamingPreview) }
            }
        }

        Composer(
            input = state.input,
            busy = state.isBusy,
            listening = state.isListening,
            onInput = onInput,
            onSend = onSend,
            onVoice = onVoice,
            onStopVoice = onStopVoice,
            onAttach = onAttach
        )
    }
}

@Composable
internal fun ProactiveSuggestionCard(
    suggestion: ProactiveEngine.ProactiveSuggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    AuraCard(
        modifier = Modifier.fillMaxWidth(),
        title = suggestion.title,
        content = {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    suggestion.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!suggestion.lastActionError.isNullOrBlank()) {
                    Text(
                        suggestion.lastActionError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AuraOutlinedButton(onClick = onDismiss) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Dismiss")
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AuraButton(onClick = onAccept) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Accept")
                        }
                    }
                }
            }
        }
    )
}

@Composable
internal fun QuickChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    AuraChip(
        label = label,
        leadingIcon = icon,
        onClick = onClick,
        modifier = Modifier
    )
}

@Composable
internal fun ChatBubble(message: ChatMessage) {
    // Glass bubbles sit on a translucent surface, so their text uses the readable on-surface color.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        ChatBubbleBody(message)
    }
}

@Composable
private fun ChatBubbleBody(message: ChatMessage) {
    val fromUser = message.sender == Sender.USER
    val segments = remember(message.text) { splitChatSegments(message.text) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(0.90f),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (fromUser) 20.dp else 5.dp,
                bottomEnd = if (fromUser) 5.dp else 20.dp
            ),
            tint = if (fromUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color.Unspecified
        ) {
            Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                if (!fromUser) {
                    val routeBadge = remember(message.provider, message.latencyMs) {
                        ChatRouteBadge.format(message.provider, message.latencyMs)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "AURA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (routeBadge.isNotEmpty()) {
                            Text(
                                routeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                }

                segments.forEachIndexed { index, segment ->
                    if (index > 0) Spacer(Modifier.height(8.dp))
                    when (segment) {
                        is ChatSegment.Prose -> SelectionContainer {
                            Text(
                                segment.text,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }

                        is ChatSegment.Code -> {
                            AuraCard(
                                modifier = Modifier.fillMaxWidth(),
                                content = {
                                    Column(
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp,
                                            vertical = 10.dp
                                        )
                                    ) {
                                        if (segment.language.isNotBlank()) {
                                            Text(
                                                segment.language,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.height(5.dp))
                                        }
                                        SelectionContainer {
                                            Text(
                                                segment.text,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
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
}

internal sealed interface ChatSegment {
    data class Prose(val text: String) : ChatSegment
    data class Code(val language: String, val text: String) : ChatSegment
}

internal fun splitChatSegments(raw: String): List<ChatSegment> {
    if (!raw.contains("```")) {
        return listOf(ChatSegment.Prose(raw))
    }

    val result = mutableListOf<ChatSegment>()
    val buffer = StringBuilder()
    var inCode = false
    var language = ""

    fun flush() {
        val value = buffer.toString().trim('\n')
        buffer.setLength(0)
        if (value.isBlank()) return
        result += if (inCode) {
            ChatSegment.Code(language = language, text = value)
        } else {
            ChatSegment.Prose(value)
        }
    }

    raw.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            flush()
            if (!inCode) {
                language = trimmed.removePrefix("```").trim().take(32)
                inCode = true
            } else {
                inCode = false
                language = ""
            }
        } else {
            if (buffer.isNotEmpty()) buffer.append('\n')
            buffer.append(line)
        }
    }
    flush()

    return result.ifEmpty { listOf(ChatSegment.Prose(raw)) }
}

@Composable
internal fun ThinkingBubble(streamingPreview: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        AuraCard(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (streamingPreview.isBlank()) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(9.dp))
                            Text("Considering the best way to handle that…")
                        } else {
                            Text(
                                streamingPreview,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        )
    }
}

@Composable
internal fun ActionApprovalCard(
    action: ButlerAction,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val check = remember(action) { ActionSafetyPolicy.check(action) }
    val riskColor = when (action.risk) {
        ActionRisk.LOW -> Color(0xFF2E6B4E)
        ActionRisk.MEDIUM -> Color(0xFF8A6500)
        ActionRisk.HIGH -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(actionIcon(action.kind), contentDescription = null)
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(action.title, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Approval required",
                        style = MaterialTheme.typography.labelMedium,
                        color = riskColor
                    )
                }
                Icon(Icons.Rounded.Security, contentDescription = null, tint = riskColor)
            }
            Spacer(Modifier.height(12.dp))
            Text(action.summary)
            if (check.targetLabel.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Target: ${check.targetLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                check.reason,
                style = MaterialTheme.typography.bodySmall,
                color = if (check.allowed) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onReject) {
                    Icon(Icons.Rounded.Close, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                AuraButton(
                    onClick = onApprove,
                    enabled = check.allowed
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (action.kind) {
                                ActionKind.REMINDER -> "Schedule"
                                ActionKind.ANALYZE_SCREEN,
                                ActionKind.ANALYZE_IMAGE -> "Analyze"
                                ActionKind.CAPTURE_SCREEN -> "Capture"
                                ActionKind.CLEAR_AURA_CACHE -> "Clean"
                                ActionKind.COOLING_ASSIST -> "Assist"
                                ActionKind.DIAL_PHONE -> if (action.payload["assistantBooking"] == "true") "Call" else "Open"
                                else -> "Continue"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Composer(
    input: String,
    busy: Boolean,
    listening: Boolean,
    onInput: (String) -> Unit,
    onSend: () -> Unit,
    onVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onAttach: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.80f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            modifier = Modifier.weight(1f),
            enabled = !busy,
            placeholder = {
                Text(if (listening) "Listening…" else "Ask AURA to handle something")
            },
            maxLines = 5,
            shape = RoundedCornerShape(24.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            leadingIcon = {
                IconButton(onClick = onAttach, enabled = !busy) {
                    Icon(
                        Icons.Rounded.AttachFile,
                        contentDescription = "Attach file",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            },
            trailingIcon = {
                IconButton(onClick = if (listening) onStopVoice else onVoice) {
                    Icon(
                        if (listening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = if (listening) "Stop listening" else "Voice input",
                        tint = if (listening) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
                }
            }
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onSend,
            enabled = input.isNotBlank() && !busy,
            modifier = Modifier
                .width(82.dp)
                .height(56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(19.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Text("Send", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
