package `in`.diganta.aurabutler

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import `in`.diganta.aurabutler.background.ReminderWorker
import `in`.diganta.aurabutler.analyzer.NotificationAccessState
import `in`.diganta.aurabutler.analyzer.NotificationVault
import `in`.diganta.aurabutler.background.WakeWordService
import `in`.diganta.aurabutler.data.AiResponseFormatter
import `in`.diganta.aurabutler.data.GeminiAiProvider
import `in`.diganta.aurabutler.data.GeminiAnalyzerProvider
import `in`.diganta.aurabutler.data.GroqAiProvider
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.data.Earth2WeatherProvider
import `in`.diganta.aurabutler.data.KeylessLiveInfoProvider
import `in`.diganta.aurabutler.data.OpenAiCompatibleProvider
import `in`.diganta.aurabutler.data.PrivateVisionProvider
import `in`.diganta.aurabutler.data.GroqVisionClient
import `in`.diganta.aurabutler.data.NvidiaRules
import `in`.diganta.aurabutler.data.NvidiaVisionClient
import `in`.diganta.aurabutler.data.PrivateDocumentProvider
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.memory.EmbeddingModelFiles
import `in`.diganta.aurabutler.voice.OwnerVoiceGuard
import `in`.diganta.aurabutler.domain.ActionExecutor
import `in`.diganta.aurabutler.domain.ActionSafetyPolicy
import `in`.diganta.aurabutler.domain.ButlerPersona
import `in`.diganta.aurabutler.domain.DirectActionPolicy
import `in`.diganta.aurabutler.domain.ExecutionResult
import `in`.diganta.aurabutler.domain.LocalButlerEngine
import `in`.diganta.aurabutler.domain.ProductionButlerEngine
import `in`.diganta.aurabutler.planning.AndroidPlanningRuntime
import `in`.diganta.aurabutler.planning.TaskPlanner
import `in`.diganta.aurabutler.planning.ProductionTaskExecutor
import `in`.diganta.aurabutler.intelligence.AndroidProactiveActionHandler
import `in`.diganta.aurabutler.intelligence.AndroidProactiveContextProvider
import `in`.diganta.aurabutler.intelligence.EncryptedProactivePersistence
import `in`.diganta.aurabutler.intelligence.ProactiveEngine
import `in`.diganta.aurabutler.intelligence.AndroidProactiveScheduler
import `in`.diganta.aurabutler.model.ActionKind
import `in`.diganta.aurabutler.model.ActionHistoryItem
import `in`.diganta.aurabutler.model.AppTab
import `in`.diganta.aurabutler.model.AuraUiState
import `in`.diganta.aurabutler.model.ButlerAction
import `in`.diganta.aurabutler.model.ButlerReply
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.chat.ChatThreadRepository
import `in`.diganta.aurabutler.model.ChatMessage
import `in`.diganta.aurabutler.model.ChatSearchHit
import `in`.diganta.aurabutler.model.ConversationContext
import `in`.diganta.aurabutler.model.MemoryItem
import `in`.diganta.aurabutler.model.ReminderItem
import `in`.diganta.aurabutler.model.Sender
import `in`.diganta.aurabutler.telephony.MissedCallDetector
import `in`.diganta.aurabutler.voice.SpeechTextSanitizer
import `in`.diganta.aurabutler.voice.VoiceDiagnostics
import `in`.diganta.aurabutler.voice.VoiceTimingDiagnostics
import `in`.diganta.aurabutler.screen.ImageInputReader
import `in`.diganta.aurabutler.document.DocumentInputReader
import `in`.diganta.aurabutler.runtime.ActionAuditLog
import `in`.diganta.aurabutler.runtime.CapabilityPolicy
import `in`.diganta.aurabutler.runtime.PolicyDecision
import `in`.diganta.aurabutler.runtime.SafeEndpointValidator
import `in`.diganta.aurabutler.runtime.ResponseQualityGate
import `in`.diganta.aurabutler.runtime.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import `in`.diganta.aurabutler.data.ButlerSystemPrompt
import `in`.diganta.aurabutler.data.DeepResearchProvider
import `in`.diganta.aurabutler.butler.DailyBriefing
import `in`.diganta.aurabutler.butler.ExpenseTracker
import `in`.diganta.aurabutler.butler.MeetingPrep
import `in`.diganta.aurabutler.butler.SmartSuggestions
import `in`.diganta.aurabutler.butler.VoiceNotes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ButlerViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SecureStore(application)
    private val modelRoutingKeys = ModelRoutingKeyStore(application)
    private val earth2Weather = Earth2WeatherProvider()
    private val localButler = LocalButlerEngine(
        liveInfo = KeylessLiveInfoProvider(application),
        generalAi = HybridAiProvider(modelRoutingKeyStore = modelRoutingKeys),
        earth2Weather = earth2Weather
    )
    private val butler = ProductionButlerEngine(
        context = application,
        store = store,
        delegate = localButler
    )
    private val actionExecutor = ActionExecutor(application)
    private val capabilityPolicy = CapabilityPolicy()
    private val audit = ActionAuditLog(application)
    private val notificationVault = NotificationVault(application)
    private val privateVisionAnalyzer = PrivateVisionProvider()
    private val privateDocumentAnalyzer = PrivateDocumentProvider()
    private val geminiAnalyzer = GeminiAnalyzerProvider()

    // Access this lazy property only inside Dispatchers.IO: its constructor
    // restores encrypted plan checkpoints from SQLite.
    private val planningRuntimeDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AndroidPlanningRuntime(getApplication())
    }
    private val planningRuntime by planningRuntimeDelegate

    @Volatile
    private var proactiveEngineInstance: ProactiveEngine? = null

    private val proactiveEngineLock = Any()

    // Constructor-time state holds defaults only. Stored state is read once on a
    // background thread by loadStartupAsync(), so the first frame never waits on disk.
    private val initialState = AuraUiState(
        transientMessage = store.consumeRecoveryNotice() ?: VoiceDiagnostics.consumeRecoveryMessage(application),
        notificationAccessGranted = NotificationAccessState.isGranted(application),
        ownerVoiceStatus = "Loading local profile..."
    )

    @Volatile
    private var startupLoaded = false
    /** Text submitted while AURA is still starting up; replayed once loading completes. */
    private var pendingSubmitText: String? = null
    private val chatRepo = ChatThreadRepository(application)
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<AuraUiState> = _uiState.asStateFlow()

    init {
        loadStartupAsync()
    }

    /** Reads stored state once at launch on a background thread, then publishes it on the main thread. */
    private fun loadStartupAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            val messages = store.loadMessagesBlocking()
            val chatIndex = chatRepo.bootstrap(messages, freshGreeting())
            val settings = store.loadSettingsBlocking()
            // loadPendingActions() drops expired entries. Persist the clean list so stale approvals cannot linger.
            val pending = store.loadPendingActionsBlocking()
            store.savePendingActionsBlocking(pending)
            if (settings.proactiveSuggestionsEnabled) {
                AndroidProactiveScheduler.ensureScheduled(getApplication())
            } else {
                AndroidProactiveScheduler.cancel(getApplication())
            }

            // Initialize missed call detector (works without being default phone app)
            MissedCallDetector.getInstance(getApplication())

            val memories = store.loadMemoriesBlocking()
            val reminders = store.loadRemindersBlocking().filter {
                it.triggerAtEpochMs > System.currentTimeMillis() - 60_000
            }
            val history = store.loadHistoryBlocking()
            val vaultCount = runCatching { notificationVault.count() }.getOrDefault(0)
            val enrolled = OwnerVoiceGuard.isEnrolled(getApplication())
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        messages = messages.ifEmpty { it.messages },
                        memories = memories,
                        reminders = reminders,
                        actionHistory = history,
                        pendingActions = pending,
                        settings = settings,
                        notificationVaultCount = vaultCount,
                        ownerVoiceEnrolled = enrolled,
                        ownerVoiceStatus = if (enrolled) {
                            "Owner voice profile is registered locally."
                        } else {
                            "Owner voice is not registered yet."
                        },
                        chatThreads = chatIndex.threads,
                        chatProjects = chatIndex.projects,
                        activeThreadId = chatIndex.activeThreadId
                    )
                }
                startupLoaded = true
                val pending = pendingSubmitText
                pendingSubmitText = null
                if (pending != null) {
                    submitText(pending)
                }
                refreshProactiveSuggestions()
            }
        }
    }

    /** Reads the saved wake-word flag directly, so launch logic never waits for the async refresh. */
    fun savedWakeWordEnabled(): Boolean = store.isWakeWordEnabled()

    fun setInput(value: String) {
        _uiState.update { it.copy(input = value.take(12_000)) }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == AppTab.ANALYZER) refreshAnalyzerStatus()
    }

    fun submitCurrentInput() {
        val text = _uiState.value.input.trim()
        if (text.isNotBlank()) submitText(text)
    }

    fun submitVoiceText(text: String) {
        setInput(text)
        submitText(text, fromVoice = true)
    }

    fun submitText(text: String, fromVoice: Boolean = false) {
        if (!startupLoaded) {
            pendingSubmitText = text.trim()
            showMessage("AURA is still loading your chats. Your message will be sent once loading finishes.")
            return
        }
        if (_uiState.value.isBusy || text.isBlank()) return
        val before = _uiState.value
        val userMessage = ChatMessage(sender = Sender.USER, text = text.trim())
        val withUser = before.messages + userMessage

        _uiState.update {
            it.copy(
                messages = withUser,
                input = "",
                isBusy = true,
                streamingPreview = "",
                selectedTab = AppTab.BUTLER,
                transientMessage = null
            )
        }
        viewModelScope.launch {
            try {
                // Encrypted persistence and semantic-memory projection can touch disk.
                // Keep both off Main so the composer and streaming indicator stay responsive.
                withContext(Dispatchers.IO) {
                    store.saveMessagesBlocking(withUser)
                }
                val projectedMemories = withContext(Dispatchers.IO) {
                    chatRepo.projectMemory(before.activeThreadId)
                }
                val requestContext = ConversationContext(
                    recentMessages = before.messages.takeLast(16),
                    deepThink = before.deepThink,
                    memories = before.memories + projectedMemories,
                    settings = before.settings
                )
                val planCommand = parsePlanningCommand(text.trim())
                val reply = if (planCommand != null) {
                    withContext(Dispatchers.IO) {
                        planningRuntime.planner.execute(planCommand, requestContext)
                    }
                } else {
                    butler.chat(
                        message = text.trim(),
                        context = requestContext,
                        onPartial = { delta ->
                            if (delta.isNotBlank()) {
                                _uiState.update { current ->
                                    current.copy(
                                        streamingPreview = (
                                            current.streamingPreview + delta
                                        ).takeLast(12_000)
                                    )
                                }
                            }
                        }
                    )
                }
                VoiceTimingDiagnostics.noteAiLatency(
                    getApplication(),
                    reply.latencyMs
                )

                val directMessages = mutableListOf<String>()
                val directHistory = mutableListOf<ActionHistoryItem>()
                val directReminders = mutableListOf<ReminderItem>()
                val approvalActions = mutableListOf<ButlerAction>()

                reply.pendingActions.forEach { action ->
                    if (!DirectActionPolicy.canExecuteImmediately(action)) {
                        approvalActions += action
                        return@forEach
                    }

                    if (
                        capabilityPolicy.evaluate(action, confirmed = true) ==
                        PolicyDecision.DENY
                    ) {
                        val reason =
                            "AURA blocked ${action.title} under the local safety policy."
                        directMessages += reason
                        directHistory += ActionHistoryItem(
                            title = action.title,
                            detail = reason,
                            approved = false
                        )
                        audit.record(
                            "action.direct.denied",
                            mapOf("kind" to action.kind.name, "title" to action.title)
                        )
                        return@forEach
                    }

                    when (val result = actionExecutor.execute(action)) {
                        is ExecutionResult.Success -> {
                            directMessages += result.detail
                            result.reminder?.let(directReminders::add)
                            directHistory += ActionHistoryItem(
                                title = action.title,
                                detail = result.detail,
                                approved = true
                            )
                            audit.record(
                                "action.direct.completed",
                                mapOf(
                                    "kind" to action.kind.name,
                                    "title" to action.title,
                                    "detail" to result.detail,
                                    "source" to "foreground"
                                )
                            )
                        }

                        is ExecutionResult.Failure -> {
                            directMessages += result.reason
                            directHistory += ActionHistoryItem(
                                title = action.title,
                                detail = result.reason,
                                approved = false
                            )
                            audit.record(
                                "action.direct.failed",
                                mapOf(
                                    "kind" to action.kind.name,
                                    "title" to action.title,
                                    "reason" to result.reason,
                                    "source" to "foreground"
                                )
                            )
                        }
                    }
                }

                val rawAssistantText = resolvedAssistantText(
                    original = reply.assistantMessage,
                    hadActions = reply.pendingActions.isNotEmpty(),
                    directMessages = directMessages,
                    approvalActions = approvalActions
                )
                val rawSpeechText = resolvedAssistantText(
                    original = reply.speechText,
                    hadActions = reply.pendingActions.isNotEmpty(),
                    directMessages = directMessages,
                    approvalActions = approvalActions
                )
                val assistantText = ResponseQualityGate.forDisplay(
                    ButlerPersona.style(
                        text = rawAssistantText,
                        intent = reply.intent,
                        settings = before.settings,
                        request = text
                    ),
                    before.settings
                )
                val speechText = SpeechTextSanitizer.clean(
                    ResponseQualityGate.forDisplay(
                        ButlerPersona.style(
                            text = rawSpeechText,
                            intent = reply.intent,
                            settings = before.settings,
                            request = text
                        ),
                        before.settings
                    )
                )
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = assistantText,
                    provider = reply.provider,
                    intent = reply.intent,
                    latencyMs = reply.latencyMs
                )

                _uiState.update { current ->
                    val mergedMemories = mergeMemories(current.memories, reply.memoryWrites)
                    current.copy(
                        messages = current.messages + assistant,
                        pendingActions = (
                            current.pendingActions + approvalActions
                            ).takeLast(12),
                        memories = mergedMemories,
                        reminders = (
                            current.reminders + directReminders
                            ).takeLast(500),
                        actionHistory = (
                            current.actionHistory + directHistory
                            ).takeLast(100),
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = directMessages.lastOrNull(),
                        speechText = if (current.settings.spokenReplies) speechText else null,
                        voiceSpeechSequence = if (fromVoice) current.speechSequence + 1 else current.voiceSpeechSequence,
                        speechSequence = current.speechSequence + 1
                    )
                }
                withContext(Dispatchers.IO) {
                    store.saveMessagesBlocking(_uiState.value.messages)
                    store.saveMemoriesBlocking(_uiState.value.memories)
                    store.saveRemindersBlocking(_uiState.value.reminders)
                    store.saveHistoryBlocking(_uiState.value.actionHistory)
                    store.savePendingActionsBlocking(_uiState.value.pendingActions)
                }
                refreshProactiveSuggestions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = error.message ?: "I could not complete that request."
                )
                _uiState.update {
                    it.copy(
                        messages = it.messages + assistant,
                        isBusy = false,
                        streamingPreview = ""
                    )
                }
                withContext(Dispatchers.IO) {
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            }
        }
    }

    /**
     * Atomically consumes a pending approval. Concurrent callbacks with the same ID
     * can therefore obtain the action at most once.
     */
    private fun claimPendingAction(
        actionId: String,
        allowedKinds: Set<ActionKind>? = null
    ): ButlerAction? {
        while (true) {
            val current = _uiState.value
            val pending = current.pendingActions.firstOrNull { it.id == actionId } ?: return null
            if (allowedKinds != null && pending.kind !in allowedKinds) return null

            val next = current.copy(
                pendingActions = current.pendingActions.filterNot { it.id == actionId }
            )
            if (_uiState.compareAndSet(current, next)) return pending
        }
    }

    fun approveAction(action: ButlerAction) {
        val candidate = _uiState.value.pendingActions.firstOrNull { it.id == action.id } ?: return
        if (
            candidate.kind == ActionKind.REMINDER &&
            !_uiState.value.settings.backgroundReminders
        ) {
            _uiState.update {
                it.copy(
                    transientMessage =
                        "Enable background reminders in Settings before scheduling this reminder."
                )
            }
            return
        }

        // Consume the exact current action with a compare-and-set. A second callback
        // cannot claim the same ID, even when both callbacks run concurrently.
        val pendingAction = claimPendingAction(action.id) ?: return
        store.savePendingActionsBlocking(_uiState.value.pendingActions)

        if (pendingAction.kind == ActionKind.REMINDER && !_uiState.value.settings.backgroundReminders) {
            // Settings changed while the action was being claimed; restore the card
            // rather than silently consuming an action the owner cannot currently use.
            _uiState.update { current ->
                if (current.pendingActions.any { it.id == pendingAction.id }) current
                else current.copy(
                    pendingActions = current.pendingActions + pendingAction,
                    transientMessage =
                        "Enable background reminders in Settings before scheduling this reminder."
                )
            }
            store.savePendingActionsBlocking(_uiState.value.pendingActions)
            return
        }

        if (pendingAction.isExpired()) {
            _uiState.update {
                it.copy(transientMessage = "That approval expired. Ask AURA to prepare the action again.")
            }
            viewModelScope.launch {
                audit.record(
                    "action.expired",
                    mapOf("kind" to pendingAction.kind.name, "title" to pendingAction.title)
                )
            }
            resolveProactiveActionAfterApproval(
                pendingAction,
                completed = false,
                detail = "Approval expired. The action was not executed."
            )
            resumePlannerAfterApproval(
                pendingAction,
                approved = false,
                detail = "Approval expired. The action was not executed."
            )
            return
        }

        if (capabilityPolicy.evaluate(pendingAction, confirmed = true) == PolicyDecision.DENY) {
            _uiState.update {
                it.copy(transientMessage = "AURA blocked this action under the local safety policy.")
            }
            viewModelScope.launch {
                audit.record(
                    "action.denied",
                    mapOf("kind" to pendingAction.kind.name, "title" to pendingAction.title)
                )
            }
            resolveProactiveActionAfterApproval(
                pendingAction,
                completed = false,
                detail = "The local capability policy denied the action."
            )
            resumePlannerAfterApproval(
                pendingAction,
                approved = false,
                detail = "The local capability policy denied the action."
            )
            return
        }

        when (val result = actionExecutor.execute(pendingAction)) {
            is ExecutionResult.Success -> {
                _uiState.update { current ->
                    val reminders = result.reminder?.let { current.reminders + it }
                        ?: current.reminders
                    val history = (
                        current.actionHistory + ActionHistoryItem(
                            title = pendingAction.title,
                            detail = result.detail,
                            approved = true
                        )
                    ).takeLast(100)
                    current.copy(
                        reminders = reminders,
                        actionHistory = history,
                        transientMessage = result.detail
                    )
                }
                store.saveRemindersBlocking(_uiState.value.reminders)
                store.saveHistoryBlocking(_uiState.value.actionHistory)
                viewModelScope.launch {
                    audit.record(
                        "action.approved",
                        mapOf(
                            "kind" to pendingAction.kind.name,
                            "title" to pendingAction.title,
                            "detail" to result.detail
                        )
                    )
                }
                resolveProactiveActionAfterApproval(
                    pendingAction,
                    completed = true,
                    detail = result.detail
                )
                resumePlannerAfterApproval(
                    pendingAction,
                    approved = true,
                    detail = result.detail
                )
            }

            is ExecutionResult.Failure -> {
                _uiState.update {
                    it.copy(transientMessage = result.reason)
                }
                viewModelScope.launch {
                    audit.record(
                        "action.failed",
                        mapOf(
                            "kind" to pendingAction.kind.name,
                            "title" to pendingAction.title,
                            "reason" to result.reason
                        )
                    )
                }
                resolveProactiveActionAfterApproval(
                    pendingAction,
                    completed = false,
                    detail = result.reason
                )
                resumePlannerAfterApproval(pendingAction, approved = false, detail = result.reason)
            }
        }
    }

    fun beginPrivateAnalysisAction(action: ButlerAction): ButlerAction? {
        val allowedKinds = setOf(
            ActionKind.ANALYZE_IMAGE,
            ActionKind.ANALYZE_SCREEN,
            ActionKind.CAPTURE_SCREEN
        )
        // Atomically consume only a matching image/screen approval. Stale or duplicate
        // activity callbacks cannot reuse the same permission grant or change its payload.
        val pendingAction = claimPendingAction(action.id, allowedKinds) ?: return null
        store.savePendingActionsBlocking(_uiState.value.pendingActions)

        val safety = ActionSafetyPolicy.check(pendingAction)
        val capabilityDenied =
            capabilityPolicy.evaluate(pendingAction, confirmed = true) == PolicyDecision.DENY
        if (!safety.allowed || capabilityDenied) {
            val rejectionReason = if (!safety.allowed) {
                safety.reason
            } else {
                "AURA blocked this private-analysis request under the local safety policy."
            }
            _uiState.update { current ->
                current.copy(transientMessage = rejectionReason)
            }
            viewModelScope.launch {
                audit.record(
                    if (!safety.allowed) "action.expired_or_unsafe" else "action.denied",
                    mapOf("kind" to pendingAction.kind.name, "title" to pendingAction.title)
                )
            }
            return null
        }

        _uiState.update { current ->
            current.copy(
                actionHistory = (
                    current.actionHistory + ActionHistoryItem(
                        title = pendingAction.title,
                        detail = "User approved the private selection or screen-sharing step.",
                        approved = true
                    )
                ).takeLast(100),
                transientMessage = "Android will now ask you what to share."
            )
        }
        store.saveHistoryBlocking(_uiState.value.actionHistory)
        return pendingAction
    }

    fun analyzeImageUri(
        uri: Uri,
        prompt: String = "Describe this image, read visible text and explain important details."
    ) {
        analyzePreparedImage(
            load = {
                withContext(Dispatchers.IO) {
                    ImageInputReader.fromUri(getApplication(), uri)
                }
            },
            prompt = prompt,
            sourceLabel = "selected image"
        )
    }

    private fun analyzeVideoUriInChat(
        app: android.content.Context,
        uri: Uri,
        mimeType: String,
        prompt: String
    ) {
        val before = _uiState.value
        val settings = before.settings
        val cloudReady = settings.aiEnabled &&
            settings.operatingMode != `in`.diganta.aurabutler.runtime.OperatingMode.DEVICE_ONLY
        if (!cloudReady || (settings.nvidiaApiKey.isBlank() && settings.geminiApiKey.isBlank())) {
            val msg = "Enable cloud AI and save an NVIDIA or Gemini API key in Settings to analyze video clips in chat."
            _uiState.update { current ->
                current.copy(
                    messages = current.messages + ChatMessage(
                        sender = Sender.AURA,
                        text = msg,
                        provider = "media-router",
                        intent = "video_analysis"
                    ),
                    transientMessage = msg
                )
            }
            return
        }

        _uiState.update { current ->
            current.copy(
                isBusy = true,
                streamingPreview = "",
                transientMessage = "Reading video clip for Cosmos 3 / Gemini reasoning..."
            )
        }
        viewModelScope.launch {
            try {
                val clipBytes = withContext(Dispatchers.IO) {
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16_384)
                    var total = 0
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > `in`.diganta.aurabutler.data.MediaReasonerRouting.MAX_INLINE_BYTES) {
                                throw java.io.IOException("Video clip exceeds the 14 MB inline limit. Trim it or pick a shorter clip.")
                            }
                            out.write(buf, 0, n)
                        }
                    } ?: throw java.io.IOException("Could not open the selected video clip.")
                    out.toByteArray()
                }
                val kb = (clipBytes.size / 1024).coerceAtLeast(1)
                val userText = buildString {
                    append("Attached video clip (").append(mimeType).append(", ").append(kb).append(" KB)")
                    if (prompt.isNotBlank()) append("\nRequest: ").append(prompt.trim().take(2_000))
                }
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + ChatMessage(sender = Sender.USER, text = userText),
                        transientMessage = "Analyzing video with Cosmos 3 Reasoner (Gemini fallback)..."
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)

                val result = `in`.diganta.aurabutler.data.MediaReasonerClient.analyze(
                    mediaBytes = clipBytes,
                    mimeType = mimeType,
                    prompt = prompt,
                    nvidiaKey = ModelRoutingKeyStore.resolveKey(modelRoutingKeys.cosmosApiKey, settings.nvidiaApiKey),
                    geminiKey = settings.geminiApiKey,
                    choice = `in`.diganta.aurabutler.data.MediaReasonerProvider.AUTO
                )
                val providerTag = if (result.modelUsed.contains("cosmos", ignoreCase = true)) {
                    "nvidia-cosmos-reasoner"
                } else {
                    "gemini-media-reasoner"
                }
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = result.answer,
                    provider = providerTag,
                    intent = "video_analysis",
                    latencyMs = result.millis
                )
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + assistant,
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = "Video analyzed by ${result.providerLabel} (${result.modelUsed})."
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            } catch (error: Exception) {
                val msg = error.message ?: "AURA could not analyze that video clip."
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + ChatMessage(
                            sender = Sender.AURA,
                            text = msg,
                            provider = "media-error",
                            intent = "video_analysis"
                        ),
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = msg
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            }
        }
    }

    private fun analyzeDocumentPageImageInChat(
        app: android.content.Context,
        uri: Uri,
        prompt: String
    ) {
        val settings = _uiState.value.settings
        _uiState.update { current ->
            current.copy(
                isBusy = true,
                streamingPreview = "",
                transientMessage = "Scanning page layout with Nemotron Page Elements v3..."
            )
        }
        viewModelScope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) {
                    val resolver = app.contentResolver
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it, null, bounds)
                    } ?: throw java.io.IOException("Could not open the selected page image.")
                    var sample = 1
                    val maxDim = 1536
                    while (kotlin.math.max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDim * 2) {
                        sample *= 2
                    }
                    val decoded = resolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(
                            it,
                            null,
                            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                        )
                    } ?: throw java.io.IOException("Could not decode the selected page image.")
                    val longest = kotlin.math.max(decoded.width, decoded.height)
                    val scaled = if (longest > maxDim) {
                        val scale = maxDim.toFloat() / longest.toFloat()
                        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                        android.graphics.Bitmap.createScaledBitmap(decoded, w, h, true).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else {
                        decoded
                    }
                    val out = java.io.ByteArrayOutputStream()
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
                    scaled.recycle()
                    out.toByteArray()
                }

                val userText = buildString {
                    append("Attached document page image")
                    if (prompt.isNotBlank()) append("\nRequest: ").append(prompt.trim().take(2_000))
                }
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + ChatMessage(sender = Sender.USER, text = userText),
                        transientMessage = "Detecting tables & charts with Nemotron Page Elements v3..."
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)

                val pageElementsKey = ModelRoutingKeyStore.resolveKey(
                    modelRoutingKeys.pageElementsApiKey,
                    settings.nvidiaApiKey
                )
                if (pageElementsKey.isBlank()) {
                    throw java.io.IOException("Add a Page Elements-specific or main NVIDIA API key before cloud document scanning.")
                }
                val layout = `in`.diganta.aurabutler.data.NemotronPageElementsClient.detect(
                    nvidiaKey = pageElementsKey,
                    imageBytes = prepared,
                    mimeType = "image/jpeg",
                    endpoint = modelRoutingKeys.pageElementsEndpoint
                )
                val sb = StringBuilder()
                sb.append(layout.summary)
                var totalMillis = layout.millis

                val extractPrompt = buildString {
                    append("Page layout elements detected: ")
                    append(
                        layout.countsByCategory.entries.joinToString(", ") { "${it.value} ${it.key}" }
                            .ifBlank { "text blocks" }
                    )
                    append(". Extract tables as clean Markdown tables, summarize charts, and answer: ")
                    append(prompt.trim().ifBlank { "Transcribe the structured content accurately." })
                }
                runCatching {
                    `in`.diganta.aurabutler.data.MediaReasonerClient.analyze(
                        mediaBytes = prepared,
                        mimeType = "image/jpeg",
                        prompt = extractPrompt,
                        nvidiaKey = ModelRoutingKeyStore.resolveKey(
                            modelRoutingKeys.cosmosApiKey,
                            settings.nvidiaApiKey
                        ),
                        geminiKey = settings.geminiApiKey,
                        choice = `in`.diganta.aurabutler.data.MediaReasonerProvider.AUTO
                    )
                }.onSuccess { res ->
                    totalMillis += res.millis
                    sb.append("\n\n").append(res.answer)
                }

                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = sb.toString(),
                    provider = "nvidia-page-elements",
                    intent = "document_layout",
                    latencyMs = totalMillis
                )
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + assistant,
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = "Document layout scan complete."
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            } catch (error: Exception) {
                val msg = error.message ?: "AURA could not scan that document page."
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + ChatMessage(
                            sender = Sender.AURA,
                            text = msg,
                            provider = "document-error",
                            intent = "document_layout"
                        ),
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = msg
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            }
        }
    }
    fun attachDocumentUri(
        uri: Uri,
        prompt: String = ""
    ) {
        if (_uiState.value.isBusy) return
        val app = getApplication<Application>()
        if (DocumentInputReader.isImage(app, uri)) {
            val currentSettings = _uiState.value.settings
            val cloudReady = currentSettings.aiEnabled &&
                currentSettings.operatingMode != `in`.diganta.aurabutler.runtime.OperatingMode.DEVICE_ONLY
            val pageElementsKey = ModelRoutingKeyStore.resolveKey(
                modelRoutingKeys.pageElementsApiKey,
                currentSettings.nvidiaApiKey
            )
            if (cloudReady && pageElementsKey.isNotBlank() &&
                `in`.diganta.aurabutler.data.ChatMediaAutoRouter.shouldScanPageElements(prompt)
            ) {
                analyzeDocumentPageImageInChat(app = app, uri = uri, prompt = prompt)
                return
            }
            analyzeImageUri(
                uri = uri,
                prompt = prompt.ifBlank {
                    "Describe this image, read visible text and explain important details."
                }
            )
            return
        }
        val attachedMime = app.contentResolver.getType(uri).orEmpty()
        if (attachedMime.startsWith("video/", ignoreCase = true)) {
            analyzeVideoUriInChat(app = app, uri = uri, mimeType = attachedMime, prompt = prompt)
            return
        }

        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                isBusy = true,
                streamingPreview = "",
                input = "",
                selectedTab = AppTab.BUTLER,
                transientMessage = "Opening the selected document privately…"
            )
        }
        viewModelScope.launch {
            try {
                val document = withContext(Dispatchers.IO) {
                    DocumentInputReader.fromUri(app, uri, prompt)
                }
                val userText = buildString {
                    append("Attached document: ${document.displayName}")
                    if (prompt.isNotBlank()) append("\nRequest: ${prompt.trim().take(4_000)}")
                }
                val userMessage = ChatMessage(sender = Sender.USER, text = userText)
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + userMessage,
                        transientMessage = "Analyzing ${document.displayName} with OpenAI-compatible…"
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)

                val result = privateDocumentAnalyzer.analyze(
                    document = document,
                    prompt = prompt,
                    settings = settings
                )
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = result.answer,
                    provider = "qwen-private-document",
                    intent = "document_analysis"
                )
                val docMemories = result.chunks.take(10).mapIndexed { index, chunk ->
                    MemoryItem(
                        label = "[DOC] ${document.displayName.take(72)} #${index + 1}",
                        value = chunk
                    )
                }
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + assistant,
                        memories = mergeMemories(current.memories, docMemories),
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = buildString {
                            append("Private document analysis complete")
                            if (result.pageCount > 0) append(" • ${result.pageCount} page(s)")
                            append(" • ${result.extractedChars} characters indexed locally")
                        },
                        speechText = if (current.settings.spokenReplies) {
                            SpeechTextSanitizer.clean(result.answer.take(2_600))
                        } else null,
                        speechSequence = current.speechSequence + 1
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
                store.saveMemoriesBlocking(_uiState.value.memories)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = error.message ?: "AURA could not analyze that document."
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + ChatMessage(
                            sender = Sender.AURA,
                            text = message,
                            provider = "document-error",
                            intent = "document_analysis"
                        ),
                        isBusy = false,
                        streamingPreview = "",
                        transientMessage = message
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            }
        }
    }

    fun analyzeScreenFile(
        path: String,
        prompt: String = "Read and explain this screen. Identify visible text, errors, controls and useful next steps."
    ) {
        analyzePreparedImage(
            load = {
                withContext(Dispatchers.IO) {
                    try {
                        ImageInputReader.fromFile(path)
                    } finally {
                        runCatching { java.io.File(path).delete() }
                    }
                }
            },
            prompt = prompt,
            sourceLabel = "screen"
        )
    }

    fun saveScreenshotFile(path: String) {
        if (path.isBlank()) return
        _uiState.update {
            it.copy(
                isBusy = true,
                transientMessage = "Saving screenshot…"
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = java.io.File(path)
                    require(source.isFile) { "Captured screen file is missing." }
                    val fileName = "AURA_${System.currentTimeMillis()}.jpg"
                    val resolver = getApplication<Application>().contentResolver
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                Environment.DIRECTORY_PICTURES + "/AURA"
                            )
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val uri = resolver.insert(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            values
                        ) ?: error("Android could not create the screenshot entry.")
                        resolver.openOutputStream(uri)?.use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("Android could not open screenshot storage.")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        uri.toString()
                    } else {
                        val folder = java.io.File(
                            getApplication<Application>().getExternalFilesDir(
                                Environment.DIRECTORY_PICTURES
                            ),
                            "AURA"
                        ).apply { mkdirs() }
                        val target = java.io.File(folder, fileName)
                        source.copyTo(target, overwrite = true)
                        target.absolutePath
                    }
                }.also {
                    runCatching { java.io.File(path).delete() }
                }
            }
            _uiState.update { current ->
                current.copy(
                    isBusy = false,
                    transientMessage = result.fold(
                        onSuccess = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                "Screenshot saved in Pictures/AURA."
                            } else {
                                "Screenshot saved in AURA's private Pictures folder."
                            }
                        },
                        onFailure = { error ->
                            error.message ?: "The screenshot could not be saved."
                        }
                    )
                )
            }
        }
    }

    fun clearNotificationHistory() {
        val removed = runCatching { notificationVault.clear() }.getOrDefault(0)
        _uiState.update {
            it.copy(
                notificationVaultCount = 0,
                transientMessage = "Removed $removed encrypted notification history item" +
                    (if (removed == 1) "." else "s.")
            )
        }
    }

    fun refreshAnalyzerStatus() {
        val app = getApplication<Application>()
        _uiState.update {
            it.copy(
                notificationAccessGranted = NotificationAccessState.isGranted(app),
                notificationVaultCount = runCatching {
                    notificationVault.count()
                }.getOrDefault(it.notificationVaultCount),
                ownerVoiceEnrolled = OwnerVoiceGuard.isEnrolled(app)
            )
        }
    }

    private fun analyzePreparedImage(
        load: suspend () -> ImageInputReader.PreparedImage,
        prompt: String,
        sourceLabel: String
    ) {
        if (_uiState.value.imageAnalysisBusy) return
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                imageAnalysisBusy = true,
                isBusy = true,
                selectedTab = AppTab.BUTLER,
                transientMessage = "Analyzing the $sourceLabel…"
            )
        }

        viewModelScope.launch {
            val result = runCatchingCancellable {
                val prepared = load()
                check(settings.analyzerEnabled && settings.screenAnalysisEnabled) {
                    "Enable Unified Analyzer and Screen and image analysis in AURA Settings before analyzing an image."
                }
                var privateError: Exception? = null

                if (privateVisionAnalyzer.isConfigured(settings)) {
                    try {
                        val answer = privateVisionAnalyzer.analyzeImage(
                            imageBytes = prepared.bytes,
                            mimeType = prepared.mimeType,
                            prompt = prompt,
                            settings = settings,
                            modelRoutingStore = modelRoutingKeys
                        )
                        return@runCatchingCancellable answer to "private-vision-route"
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        privateError = error
                    }
                }

                val privateGemmaConfigured =
                    settings.privateVisionEnabled &&
                    settings.localAiApiKey.isNotBlank() &&
                    settings.privateVisionEndpoint.isNotBlank()
                if (
                    privateError != null &&
                    privateGemmaConfigured &&
                    NvidiaRules.isTaskApiReady(settings)
                ) {
                    try {
                        val answer = withContext(Dispatchers.IO) {
                            NvidiaVisionClient.analyze(
                                prepared.bytes,
                                prepared.mimeType,
                                prompt,
                                settings,
                                modelRoutingKeys
                            )
                        }
                        return@runCatchingCancellable answer to "nvidia-vision-fallback"
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        privateError = IllegalStateException(
                            "OpenAI-compatible vision failed: ${privateError?.message.orEmpty()}. NVIDIA Vision failed: ${error.message}",
                            error
                        )
                    }
                }

                val selectedProvider = HybridAiProvider.normalizeProvider(settings.aiProvider)
                val publicVisionOrder = when (selectedProvider) {
                    HybridAiProvider.PROVIDER_GROQ ->
                        listOf(HybridAiProvider.PROVIDER_GROQ, HybridAiProvider.PROVIDER_GEMINI)
                    HybridAiProvider.PROVIDER_GEMINI ->
                        listOf(HybridAiProvider.PROVIDER_GEMINI, HybridAiProvider.PROVIDER_GROQ)
                    else ->
                        listOf(HybridAiProvider.PROVIDER_GROQ, HybridAiProvider.PROVIDER_GEMINI)
                }
                val publicFailures = mutableListOf<String>()
                var publicAnswer: Pair<String, String>? = null

                val publicVisionAllowed =
                    settings.aiEnabled &&
                    settings.analyzerEnabled &&
                    settings.screenAnalysisEnabled &&
                    settings.operatingMode in setOf(
                        `in`.diganta.aurabutler.runtime.OperatingMode.PUBLIC_CLOUD,
                        `in`.diganta.aurabutler.runtime.OperatingMode.AUTOMATIC
                    )

                if (publicVisionAllowed) {
                    for (provider in publicVisionOrder) {
                        val providerConfigured = when (provider) {
                            HybridAiProvider.PROVIDER_GROQ -> settings.groqApiKey.isNotBlank()
                            HybridAiProvider.PROVIDER_GEMINI -> settings.geminiApiKey.isNotBlank()
                            else -> false
                        }
                        if (
                            !providerConfigured ||
                            !HybridAiProvider.publicProviderAllowed(settings, provider)
                        ) {
                            continue
                        }

                        try {
                            val answer = when (provider) {
                                HybridAiProvider.PROVIDER_GROQ -> GroqVisionClient.analyze(
                                    imageBytes = prepared.bytes,
                                    mimeType = prepared.mimeType,
                                    prompt = prompt,
                                    settings = settings
                                )
                                HybridAiProvider.PROVIDER_GEMINI -> geminiAnalyzer.analyzeScreen(
                                    imageBytes = prepared.bytes,
                                    mimeType = prepared.mimeType,
                                    prompt = prompt,
                                    settings = settings
                                )
                                else -> continue
                            }
                            val label = if (provider == HybridAiProvider.PROVIDER_GROQ) {
                                "groq-vision-fallback"
                            } else {
                                "gemini-vision-fallback"
                            }
                            publicAnswer = answer to label
                            break
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            publicFailures +=
                                (if (provider == HybridAiProvider.PROVIDER_GROQ) "Groq Vision: " else "Gemini Vision: ") +
                                (error.message ?: error.javaClass.simpleName).replace('\n', ' ').take(220)
                        }
                    }
                }

                publicAnswer ?: throw IllegalStateException(
                    listOfNotNull(
                        privateError?.message,
                        publicFailures.takeIf { it.isNotEmpty() }?.joinToString(" Then ")
                    ).joinToString(" Then ").ifBlank {
                        "No configured vision provider is currently permitted. Enable OpenAI-compatible vision/NVIDIA, select Gemini or Groq, or explicitly enable public AI fallback."
                    }
                )
            }
            val outcome = result.getOrElse { error ->
                (error.message ?: "AURA could not analyze the $sourceLabel.") to
                    "vision-error"
            }
            val displayText = AiResponseFormatter.plainText(outcome.first)
            val assistant = ChatMessage(
                sender = Sender.AURA,
                text = displayText,
                provider = outcome.second,
                intent = "analyze_image"
            )
            _uiState.update { current ->
                current.copy(
                    messages = current.messages + assistant,
                    imageAnalysisBusy = false,
                    isBusy = false,
                    transientMessage = if (result.isSuccess) {
                        "$sourceLabel analysis complete."
                    } else {
                        "The $sourceLabel could not be analyzed."
                    },
                    speechText = if (
                        result.isSuccess && current.settings.spokenReplies
                    ) {
                        SpeechTextSanitizer.clean(displayText)
                            .take(2_600)
                    } else {
                        null
                    },
                    speechSequence = current.speechSequence + 1
                )
            }
            store.saveMessagesBlocking(_uiState.value.messages)
        }
    }

    fun rejectAction(action: ButlerAction) {
        _uiState.update { current ->
            val history = (
                current.actionHistory + ActionHistoryItem(
                    title = action.title,
                    detail = "Cancelled before execution.",
                    approved = false
                )
            ).takeLast(100)
            current.copy(
                pendingActions = current.pendingActions.filterNot { it.id == action.id },
                actionHistory = history,
                transientMessage = "Cancelled. Nothing was changed."
            )
        }
        store.saveHistoryBlocking(_uiState.value.actionHistory)
        store.savePendingActionsBlocking(_uiState.value.pendingActions)
        viewModelScope.launch {
            audit.record(
                "action.cancelled",
                mapOf("kind" to action.kind.name, "title" to action.title)
            )
        }
        resolveProactiveActionAfterApproval(
            action,
            completed = false,
            detail = "The user declined the proposed action."
        )
        resumePlannerAfterApproval(
            action,
            approved = false,
            detail = "The user declined the proposed action."
        )
    }

    fun removeMemory(item: MemoryItem) {
        _uiState.update {
            it.copy(
                memories = it.memories.filterNot { memory -> memory.id == item.id },
                transientMessage = "Memory removed."
            )
        }
        store.saveMemoriesBlocking(_uiState.value.memories)
    }

    fun removeReminder(id: String) {
        ReminderWorker.cancel(getApplication(), id)
        _uiState.update {
            it.copy(
                reminders = it.reminders.filterNot { reminder -> reminder.id == id },
                transientMessage = "Reminder cancelled."
            )
        }
        store.saveRemindersBlocking(_uiState.value.reminders)
    }

    fun enrollOwnerVoice() {
        if (_uiState.value.ownerVoiceEnrollmentBusy) return
        _uiState.update {
            it.copy(
                ownerVoiceEnrollmentBusy = true,
                ownerVoiceStatus = "Preparing private owner voice registration…",
                transientMessage = "Voice registration uses five quality-checked local samples. No raw audio is saved."
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val appContext = getApplication<Application>()
            val wakeWasEnabled = store.loadSettingsBlocking().wakeWordEnabled
            if (wakeWasEnabled) {
                // WakeWordService owns the microphone while KWS is active. Pause it
                // during enrollment so the owner samples are not competing
                // with the persistent wake AudioRecord, then restore it below.
                WakeWordService.setEnabled(appContext, false)
                kotlinx.coroutines.delay(450L)
            }

            val result = try {
                OwnerVoiceGuard.enrollFromMicrophone(appContext) { progress ->
                    _uiState.update { state -> state.copy(ownerVoiceStatus = progress) }
                }
            } finally {
                if (wakeWasEnabled) {
                    kotlinx.coroutines.delay(250L)
                    WakeWordService.setEnabled(appContext, true)
                }
            }
            if (result.success) {
                val updatedSettings = store.loadSettingsBlocking().copy(
                    ownerVoiceLockEnabled = true,
                    ownerVoiceThreshold = OwnerVoiceGuard.DEFAULT_THRESHOLD
                )
                store.saveSettingsBlocking(updatedSettings)
                _uiState.update {
                    it.copy(
                        settings = updatedSettings,
                        ownerVoiceEnrolled = true,
                        ownerVoiceEnrollmentBusy = false,
                        ownerVoiceStatus = result.message,
                        transientMessage = "Owner voice registered. Voice Lock is now ON."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        ownerVoiceEnrollmentBusy = false,
                        ownerVoiceStatus = result.message,
                        transientMessage = result.message
                    )
                }
            }
        }
    }

    fun clearOwnerVoice() {
        OwnerVoiceGuard.clearEnrollment(getApplication())
        val updatedSettings = store.loadSettingsBlocking().copy(ownerVoiceLockEnabled = false)
        store.saveSettingsBlocking(updatedSettings)
        _uiState.update {
            it.copy(
                settings = updatedSettings,
                ownerVoiceEnrolled = false,
                ownerVoiceEnrollmentBusy = false,
                ownerVoiceStatus = "Owner voice profile removed. Voice Lock is OFF.",
                transientMessage = "Owner voice profile removed from this phone."
            )
        }
    }

    fun saveSettings(settings: ButlerSettings) {
        saveSettingsInternal(settings, afterPersist = null)
    }

    fun saveSettingsAndThen(settings: ButlerSettings, afterPersist: () -> Unit) {
        saveSettingsInternal(settings, afterPersist)
    }

    private fun saveSettingsInternal(
        settings: ButlerSettings,
        afterPersist: (() -> Unit)?
    ) {
        val normalized = try {
            settings.copy(
            preferredName = settings.preferredName.trim().ifBlank { "Diganta" },
            formOfAddress = settings.formOfAddress.trim().ifBlank { "Diganta" },
            homeCity = settings.homeCity.trim().ifBlank { "Kadra, Chandrakona Road" },
            homeLatitude = settings.homeLatitude.coerceIn(-90.0, 90.0),
            homeLongitude = settings.homeLongitude.coerceIn(-180.0, 180.0),
            ownerVoiceLockEnabled = settings.ownerVoiceLockEnabled &&
                OwnerVoiceGuard.isEnrolled(getApplication()),
            ownerVoiceThreshold = settings.ownerVoiceThreshold.coerceIn(
                OwnerVoiceGuard.DEFAULT_THRESHOLD,
                0.80f
            ),
            speechLanguage = settings.speechLanguage.takeIf {
                it in setOf("auto", "en", "bn", "hi")
            } ?: "auto",
            aiProvider = HybridAiProvider.normalizeProvider(settings.aiProvider),
            geminiApiKey = settings.geminiApiKey.trim().take(260),
            geminiModel = settings.geminiModel.takeIf {
                it in setOf(
                    GeminiAiProvider.MODEL_FAST,
                    GeminiAiProvider.MODEL_QUALITY
                )
            } ?: GeminiAiProvider.MODEL_FAST,
            groqApiKey = settings.groqApiKey.trim().take(220),
            nvidiaApiKey = settings.nvidiaApiKey.trim().take(220),
            aiModel = settings.aiModel.takeIf {
                it in setOf(
                    GroqAiProvider.MODEL_FAST,
                    GroqAiProvider.MODEL_QUALITY
                )
            } ?: GroqAiProvider.MODEL_FAST,
            localAiEndpoint = SafeEndpointValidator.normalizeOrDefault(
                settings.localAiEndpoint,
                "https://api.openai.com/v1/chat/completions"
            ),
            localAiModel = settings.localAiModel.trim()
                .ifBlank { "gpt-4o-mini" }
                .take(120),
            localAiApiKey = settings.localAiApiKey.trim().take(260),
            privateVisionEndpoint = SafeEndpointValidator.normalizeOrDefault(
                settings.privateVisionEndpoint,
                "https://api.openai.com/v1/chat/completions"
            ),
            privateVisionModel = settings.privateVisionModel.trim()
                .ifBlank { "gpt-4o" }
                .take(120),
            researchEndpoint = settings.researchEndpoint.trim(),
            researchMode = DeepResearchProvider.normalizeMode(settings.researchMode),
            responseStyle = ButlerSystemPrompt.normalizeStyle(settings.responseStyle),
            notificationRetentionDays = settings.notificationRetentionDays.coerceIn(1, 30),
            butlerBanterLevel = settings.butlerBanterLevel.coerceIn(0, 2),
            callAssistant = settings.callAssistant.copy(
                enabled = settings.callAssistant.enabled,
                ringDelaySeconds = settings.callAssistant.ringDelaySeconds.coerceIn(
                    `in`.diganta.aurabutler.callassistant.CallAssistantConfig.MIN_RING_DELAY_SECONDS,
                    `in`.diganta.aurabutler.callassistant.CallAssistantConfig.MAX_RING_DELAY_SECONDS
                ),
                recordingEnabled = settings.callAssistant.recordingEnabled,
                disclosureNotice = settings.callAssistant.disclosureNotice,
                greeting = settings.callAssistant.greeting.take(500),
                ownerTitle = settings.callAssistant.ownerTitle.take(64),
                languagePriority = settings.callAssistant.languagePriority.takeIf {
                    it.split(",").all { it.trim() in setOf("bn", "hi", "en") }
                } ?: "bn,hi,en",
                takeOverEnabled = settings.callAssistant.takeOverEnabled
            )
            )
        } catch (error: `in`.diganta.aurabutler.runtime.EndpointValidationException) {
            _uiState.update {
                it.copy(
                    transientMessage = "Settings were not saved. ${error.message ?: "The configured HTTPS endpoint is not allowed."} Check the text and vision endpoint URLs."
                )
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            store.saveSettingsBlocking(normalized)
            if (afterPersist != null) {
                withContext(Dispatchers.Main.immediate) { afterPersist() }
            }
        }
        val imageStorePersistent = `in`.diganta.aurabutler.image.ImageSettings(getApplication()).isPersistentStorageAvailable
        val modelKeyStorePersistent = modelRoutingKeys.isPersistentStorageAvailable
        val allSettingsPersistent = store.isPersistentStorageAvailable() && imageStorePersistent && modelKeyStorePersistent
        // Keep model provisioning in sync with a live settings change.
        // WorkManager applies the same unmetered-network and battery constraints
        // used during startup; no model download or hashing runs on the UI thread.
        if (normalized.semanticMemoryEnabled) {
            EmbeddingModelFiles.enqueueIfMissing(getApplication())
        } else {
            EmbeddingModelFiles.cancelPendingDownload(getApplication())
        }
        _uiState.update {
            it.copy(
                settings = normalized,
                transientMessage = if (!allSettingsPersistent) {
                    "WARNING: Some encrypted settings could not be unlocked. Changes are temporary in RAM and will not survive app restart. Existing encrypted files were preserved. Restore Android Keystore access before relying on saved API keys."
                } else if (
                    normalized.aiEnabled &&
                    HybridAiProvider.configuredProviderLabel(normalized) != "local-only"
                ) {
                    "Settings saved securely. Local commands stay offline; optional AI route: " +
                        HybridAiProvider.configuredProviderLabel(normalized) + "."
                } else {
                    "Settings saved securely. AURA will use local memory, phone commands and keyless internet tools."
                }
            )
        }
        if (normalized.proactiveSuggestionsEnabled) {
            AndroidProactiveScheduler.ensureScheduled(getApplication())
        } else {
            AndroidProactiveScheduler.cancel(getApplication())
        }
        refreshProactiveSuggestions()
    }

    fun refreshFromStore() {
        if (!startupLoaded) return // the startup load is already reading this state
        val before = _uiState.value
        viewModelScope.launch(Dispatchers.IO) {
            val messages = store.loadMessagesBlocking()
            val memories = store.loadMemoriesBlocking()
            val reminders = store.loadRemindersBlocking()
            val pending = store.loadPendingActionsBlocking()
            val history = store.loadHistoryBlocking()
            val settings = store.loadSettingsBlocking()
            val granted = NotificationAccessState.isGranted(getApplication())
            val vaultCount = runCatching { notificationVault.count() }
                .getOrDefault(before.notificationVaultCount)
            withContext(Dispatchers.Main) {
                // A field is replaced only if nothing changed it while it was being read.
                _uiState.update { now ->
                    now.copy(
                        messages = if (now.messages === before.messages) messages.ifEmpty { now.messages } else now.messages,
                        memories = if (now.memories === before.memories) memories else now.memories,
                        reminders = if (now.reminders === before.reminders) reminders else now.reminders,
                        pendingActions = if (now.pendingActions === before.pendingActions) pending else now.pendingActions,
                        actionHistory = if (now.actionHistory === before.actionHistory) history else now.actionHistory,
                        settings = if (now.settings === before.settings) settings else now.settings,
                        notificationAccessGranted = granted,
                        notificationVaultCount = vaultCount
                    )
                }
                refreshProactiveSuggestions()
            }
        }
    }

    // ---- Chats: threads, pinning, projects and search ----

    fun startNewChat(projectId: String? = null) {
        if (_uiState.value.isBusy) {
            showMessage("Wait for the current reply to finish before starting a new chat.")
            return
        }
        val thread = chatRepo.createThread(projectId)
        activateChat(thread.id, persistCurrent = true)
    }

    fun switchChat(threadId: String) {
        val current = _uiState.value
        if (threadId == current.activeThreadId) return
        if (current.isBusy) {
            showMessage("Wait for the current reply to finish before switching chats.")
            return
        }
        activateChat(threadId, persistCurrent = true)
    }

    fun deleteChat(threadId: String) {
        val current = _uiState.value
        if (current.isBusy) {
            showMessage("Wait for the current reply to finish before deleting a chat.")
            return
        }
        val wasActive = threadId == current.activeThreadId
        chatRepo.deleteThread(threadId)
        if (!wasActive) {
            refreshChatList()
            return
        }
        val next = chatRepo.index().threads.maxByOrNull { it.updatedAtEpochMs }
        if (next != null) {
            activateChat(next.id, persistCurrent = false)
        } else {
            startNewChat()
        }
    }

    fun renameChat(threadId: String, title: String) {
        chatRepo.renameThread(threadId, title)
        refreshChatList()
    }

    fun togglePinChat(threadId: String) {
        chatRepo.togglePin(threadId)
        refreshChatList()
    }

    fun moveChatToProject(threadId: String, projectId: String?) {
        chatRepo.moveThread(threadId, projectId)
        refreshChatList()
    }

    fun createChatProject(name: String, instructions: String) {
        chatRepo.createProject(name, instructions)
        refreshChatList()
    }

    fun deleteChatProject(projectId: String) {
        chatRepo.deleteProject(projectId)
        refreshChatList()
    }

    /** Saves the active chat's messages into its thread and refreshes the list. Runs off the main thread. */
    fun syncActiveChat() {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _uiState.value
            chatRepo.saveMessages(current.activeThreadId, current.messages)
            refreshChatList()
        }
    }

    suspend fun searchChats(query: String): List<ChatSearchHit> =
        withContext(Dispatchers.IO) { chatRepo.search(query) }

    private fun refreshChatList() {
        val index = chatRepo.index()
        _uiState.update { it.copy(chatThreads = index.threads, chatProjects = index.projects) }
    }

    private fun activateChat(threadId: String, persistCurrent: Boolean) {
        val current = _uiState.value
        if (persistCurrent) {
            chatRepo.saveMessages(current.activeThreadId, current.messages)
        }
        val target = chatRepo.loadMessages(threadId).ifEmpty { listOf(freshGreeting()) }
        store.saveMessagesBlocking(target)
        store.savePendingActionsBlocking(emptyList())
        chatRepo.setActive(threadId)
        val index = chatRepo.index()
        _uiState.update {
            it.copy(
                messages = target,
                pendingActions = emptyList(),
                activeThreadId = threadId,
                chatThreads = index.threads,
                chatProjects = index.projects
            )
        }
    }

    private fun bootstrapChats() {
        val index = chatRepo.bootstrap(store.loadMessagesBlocking(), freshGreeting())
        _uiState.update {
            it.copy(
                chatThreads = index.threads,
                chatProjects = index.projects,
                activeThreadId = index.activeThreadId
            )
        }
    }

    private fun freshGreeting(): ChatMessage = ChatMessage(
        sender = Sender.AURA,
        text = "A fresh conversation is ready. What may I take care of?"
    )

    fun toggleDeepThink() {
        val enabled = !_uiState.value.deepThink
        _uiState.update { it.copy(deepThink = enabled) }
        showMessage(
            if (enabled) {
                "Deep think is on. Questions are researched on the web first, and answers list their sources."
            } else {
                "Deep think is off."
            }
        )
    }

    fun clearConversation() {
        val greeting = ChatMessage(
            sender = Sender.AURA,
            text = "A fresh conversation is ready. What may I take care of?"
        )
        _uiState.update { it.copy(messages = listOf(greeting), pendingActions = emptyList()) }
        store.clearConversationBlocking()
        store.saveMessagesBlocking(listOf(greeting))
        store.savePendingActionsBlocking(emptyList())
    }

    fun setListening(value: Boolean) {
        _uiState.update { it.copy(isListening = value) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(transientMessage = message) }
    }

    fun consumeTransientMessage() {
        _uiState.update { it.copy(transientMessage = null) }
    }

    private suspend fun proactiveEngine(): ProactiveEngine = withContext(Dispatchers.IO) {
        val application = getApplication<Application>()
        val currentSettings = _uiState.value.settings
        val semantic = if (currentSettings.semanticMemoryEnabled) butler.semanticMemoryForProactive() else null
        val existing = proactiveEngineInstance
        if (existing != null) {
            existing.updateSettings(currentSettings)
            existing.updateSemanticMemory(semantic)
            existing
        } else {
            synchronized(proactiveEngineLock) {
                proactiveEngineInstance?.let { current ->
                    current.updateSettings(currentSettings)
                    current.updateSemanticMemory(semantic)
                    return@withContext current
                }
                ProactiveEngine(
                    aiProvider = HybridAiProvider(modelRoutingKeyStore = modelRoutingKeys),
                    semanticMemory = semantic,
                    settings = currentSettings,
                    contextProvider = AndroidProactiveContextProvider(application) {
                        val state = _uiState.value
                        ConversationContext(
                            recentMessages = state.messages.takeLast(16),
                            memories = state.memories,
                            settings = state.settings
                        )
                    },
                    persistence = EncryptedProactivePersistence(application),
                    actionHandler = AndroidProactiveActionHandler(application, planningRuntime)
                ).also { engine ->
                    proactiveEngineInstance = engine
                }
            }
        }
    }

    fun refreshProactiveSuggestions() {
        if (!_uiState.value.settings.proactiveSuggestionsEnabled) {
            AndroidProactiveScheduler.cancel(getApplication())
            _uiState.update { it.copy(proactiveSuggestions = emptyList()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = proactiveEngine()
                val state = _uiState.value
                val context = ConversationContext(
                    recentMessages = state.messages.takeLast(16),
                    memories = state.memories,
                    settings = state.settings
                )
                engine.refreshNow()
                val suggestions = engine.getSuggestions(context)
                val expiredApprovals = engine.expirePendingApprovals()
                expiredApprovals.forEach { action ->
                    resumePlannerAfterApproval(
                        action,
                        approved = false,
                        detail = "Approval expired while AURA was closed. The action was not executed."
                    )
                }
                val recoveredApprovals = engine.getPendingApprovalActions()
                _uiState.update { current ->
                    current.copy(
                        proactiveSuggestions = suggestions,
                        pendingActions = (
                            current.pendingActions.filterNot { pending ->
                                recoveredApprovals.any { it.id == pending.id }
                            } + recoveredApprovals
                        ).takeLast(12)
                    )
                }
                store.savePendingActionsBlocking(_uiState.value.pendingActions)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        proactiveSuggestions = emptyList(),
                        transientMessage = "Proactive suggestions are temporarily unavailable: " +
                            (error.message ?: error.javaClass.simpleName)
                    )
                }
            }
        }
    }

    fun acceptProactiveSuggestion(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = proactiveEngine()
                val state = _uiState.value
                val context = ConversationContext(
                    recentMessages = state.messages.takeLast(16),
                    memories = state.memories,
                    settings = state.settings
                )
                val result = engine.acceptSuggestionDetailed(id, context)
                if (result.pendingApproval != null) {
                    _uiState.update { current ->
                        current.copy(
                            pendingActions = (
                                current.pendingActions.filterNot { it.id == result.pendingApproval.id } +
                                    result.pendingApproval
                            ).takeLast(12),
                            transientMessage = "Review and approve the suggested action before AURA executes it."
                        )
                    }
                    store.savePendingActionsBlocking(_uiState.value.pendingActions)
                } else if (result.completed && !result.detail.isNullOrBlank()) {
                    val message = ChatMessage(
                        sender = Sender.AURA,
                        text = result.detail,
                        provider = "proactive",
                        intent = "proactive_accepted"
                    )
                    _uiState.update { current ->
                        current.copy(
                            messages = current.messages + message,
                            transientMessage = result.detail
                        )
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                } else if (!result.error.isNullOrBlank()) {
                    _uiState.update { it.copy(transientMessage = result.error) }
                }
                _uiState.update { it.copy(proactiveSuggestions = engine.getSuggestions(context)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(transientMessage = "The proactive action could not be completed: " +
                        (error.message ?: error.javaClass.simpleName))
                }
            }
        }
    }

    fun dismissProactiveSuggestion(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = proactiveEngine()
                engine.dismissSuggestion(id)
                val state = _uiState.value
                _uiState.update {
                    it.copy(proactiveSuggestions = engine.getSuggestions(
                        ConversationContext(
                            recentMessages = state.messages.takeLast(16),
                            memories = state.memories,
                            settings = state.settings
                        )
                    ))
                }
            } catch (error: Exception) {
                _uiState.update { it.copy(transientMessage = error.message ?: "Could not dismiss suggestion.") }
            }
        }
    }

    private fun resolveProactiveActionAfterApproval(
        action: ButlerAction,
        completed: Boolean,
        detail: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = proactiveEngine()
                if (engine.resolveActionApproval(action.id, completed, detail)) {
                    val state = _uiState.value
                    _uiState.update {
                        it.copy(proactiveSuggestions = engine.getSuggestions(
                            ConversationContext(
                                recentMessages = state.messages.takeLast(16),
                                memories = state.memories,
                                settings = state.settings
                            )
                        ))
                    }
                }
            } catch (error: Exception) {
                // Log but don't surface; the approval flow already completed.
            }
        }
    }

    private fun resumePlannerAfterApproval(
        action: ButlerAction,
        approved: Boolean,
        detail: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                planningRuntime.resumeAfterApproval(action, approved, detail)
            } catch (error: Exception) {
                // Planner may not have a pending step for this action; ignore.
            }
        }
    }

    private fun parsePlanningCommand(text: String): TaskPlanner.PlanCommand? {
        val lower = text.trim().lowercase()
        return when {
            lower.startsWith("plan ") -> TaskPlanner.PlanCommand.Create(text.substring(5).trim())
            lower.startsWith("cancel plan") -> TaskPlanner.PlanCommand.Cancel(text.substring(11).trim())
            lower.startsWith("resume plan") -> TaskPlanner.PlanCommand.Resume(text.substring(11).trim())
            lower == "list plans" -> TaskPlanner.PlanCommand.List
            lower == "show plan" -> TaskPlanner.PlanCommand.Show
            else -> null
        }
    }

    private fun resolvedAssistantText(
        original: String,
        hadActions: Boolean,
        directMessages: List<String>,
        approvalActions: List<ButlerAction>
    ): String {
        if (directMessages.isNotEmpty()) {
            return directMessages.joinToString("\n\n")
        }
        if (approvalActions.isNotEmpty()) {
            return approvalActions.map { "Ready: ${it.title} — ${it.summary}" }.joinToString("\n\n")
        }
        return original
    }

    private fun mergeMemories(
        existing: List<MemoryItem>,
        incoming: List<MemoryItem>
    ): List<MemoryItem> {
        val seen = existing.map { it.label.lowercase() }.toMutableSet()
        val merged = existing.toMutableList()
        incoming.forEach { item ->
            if (item.label.lowercase() !in seen) {
                merged.add(item)
                seen.add(item.label.lowercase())
            }
        }
        return merged.takeLast(500)
    }

    // ==================== NEW BUTLER FEATURES ====================

    /** Generates a daily briefing (morning/evening) with weather, calendar, reminders, news. */
    fun generateDailyBriefing(briefingType: DailyBriefing.BriefingType = DailyBriefing.getCurrentBriefingType()) {
        viewModelScope.launch {
            try {
                val settings = _uiState.value.settings
                val briefing = DailyBriefing.generateBriefing(getApplication(), settings, briefingType)
                val displayText = DailyBriefing.formatForDisplay(briefing)
                val speechText = if (settings.spokenReplies) DailyBriefing.formatForSpeech(briefing) else null

                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = displayText,
                    provider = "daily-briefing",
                    intent = "daily_briefing"
                )
                _uiState.update { current ->
                    current.copy(
                        messages = current.messages + assistant,
                        speechText = speechText,
                        speechSequence = current.speechSequence + 1
                    )
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            } catch (error: Exception) {
                showMessage("Could not generate briefing: ${error.message}")
            }
        }
    }

    /** Saves a voice note from transcribed text. */
    fun saveVoiceNote(transcript: String, durationSeconds: Int = 0) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val note = VoiceNotes.saveVoiceNote(getApplication(), transcript, durationSeconds)
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "🎙️ Voice note saved: \"${note.transcript.take(100)}\" ${note.tags.joinToString(" ")}",
                    provider = "voice-notes",
                    intent = "voice_note_saved"
                )
                _uiState.update { current ->
                    current.copy(messages = current.messages + assistant)
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            } catch (error: Exception) {
                showMessage("Could not save voice note: ${error.message}")
            }
        }
    }

    /** Gets recent voice notes. */
    fun getVoiceNotes(limit: Int = 20) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val notes = VoiceNotes.getVoiceNotes(getApplication(), limit)
                if (notes.isEmpty()) {
                    showMessage("No voice notes yet. Start speaking to create one!")
                    return@launch
                }
                val displayText = notes.mapIndexed { index, note ->
                    "${index + 1}. ${note.transcript.take(150)} ${note.tags.joinToString(" ")}"
                }.joinToString("\n\n")
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "🎙️ Your voice notes:\n\n$displayText",
                    provider = "voice-notes",
                    intent = "voice_notes_list"
                )
                _uiState.update { current ->
                    current.copy(messages = current.messages + assistant)
                }
                store.saveMessagesBlocking(_uiState.value.messages)
            } catch (error: Exception) {
                showMessage("Could not load voice notes: ${error.message}")
            }
        }
    }

    /** Generates meeting preparation briefing. */
    fun generateMeetingPrep(title: String, timeEpochMs: Long, location: String? = null, attendees: List<String> = emptyList()) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prep = MeetingPrep.generateMeetingPrep(getApplication(), title, timeEpochMs, location, attendees)
                val displayText = MeetingPrep.formatForDisplay(prep)
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = displayText,
                    provider = "meeting-prep",
                    intent = "meeting_prep"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not generate meeting prep: ${error.message}")
            }
        }
    }

    /** Gets smart contextual suggestions. */
    fun getSmartSuggestions(currentLocation: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val settings = _uiState.value.settings
                val suggestions = SmartSuggestions.generateSuggestions(getApplication(), settings, currentLocation)
                val displayText = if (suggestions.isEmpty()) {
                    "No suggestions right now. All caught up! 🎉"
                } else {
                    suggestions.mapIndexed { index, s ->
                        "${index + 1}. ${s.category.icon} ${s.title}: ${s.description}"
                    }.joinToString("\n\n")
                }
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "💡 Smart suggestions:\n\n$displayText",
                    provider = "smart-suggestions",
                    intent = "smart_suggestions"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not generate suggestions: ${error.message}")
            }
        }
    }

    /** Logs an expense from natural language. */
    fun logExpense(text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val entry = ExpenseTracker.logExpense(getApplication(), text)
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "💰 Logged: ${ExpenseTracker.formatCurrency(entry.amount)} - ${entry.description} [${entry.category.icon} ${entry.category.name}]",
                    provider = "expense-tracker",
                    intent = "expense_logged"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not log expense: ${error.message}")
            }
        }
    }

    /** Gets monthly budget summary. */
    fun getBudgetSummary() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val summary = ExpenseTracker.getBudgetSummary(getApplication())
                val displayText = ExpenseTracker.formatBudgetSummary(summary)
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = displayText,
                    provider = "expense-tracker",
                    intent = "budget_summary"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not get budget summary: ${error.message}")
            }
        }
    }

    /** Adds item to shopping list. */
    fun addShoppingItem(name: String, quantity: String = "1", estimatedPrice: Double? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val item = ExpenseTracker.addShoppingItem(getApplication(), name, quantity, estimatedPrice)
                val priceText = item.estimatedPrice?.let { ExpenseTracker.formatCurrency(it) } ?: ""
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "🛒 Added to shopping list: ${item.quantity}x ${item.name} $priceText",
                    provider = "expense-tracker",
                    intent = "shopping_item_added"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not add to shopping list: ${error.message}")
            }
        }
    }

    /** Shows current shopping list. */
    fun showShoppingList() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val items = ExpenseTracker.getShoppingList(getApplication())
                val displayText = ExpenseTracker.formatShoppingList(items)
                val assistant = ChatMessage(
                    sender = Sender.AURA,
                    text = "🛒 Your shopping list:\n\n$displayText",
                    provider = "expense-tracker",
                    intent = "shopping_list"
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { current ->
                        current.copy(messages = current.messages + assistant)
                    }
                    store.saveMessagesBlocking(_uiState.value.messages)
                }
            } catch (error: Exception) {
                showMessage("Could not load shopping list: ${error.message}")
            }
        }
    }
}
