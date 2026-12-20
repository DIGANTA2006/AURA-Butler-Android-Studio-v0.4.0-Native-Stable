# AURA Butler — Complete Feature & Function Inventory

*Generated from codebase analysis (v0.20.0, compileSdk 36)*

---

## 1. VOICE & SPEECH

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Wake Word Detection** | `WakeWordService` | ✅ Implemented | `WakeWordService.kt`, `aura_keywords.txt` |
| **Offline Speech-to-Text (Whisper)** | `OfflineWhisperEngine` | ✅ Implemented | `OfflineWhisperEngine.kt`, `voice/whisper/*.onnx` |
| **Offline Text-to-Speech (Piper)** | `PiperSpeaker` | ✅ Implemented | `PiperSpeaker.kt`, `voice/piper/*.onnx` |
| **Speaker Verification (Owner Voice Lock)** | `OwnerVoiceGuard` | ✅ Implemented | `OwnerVoiceGuard.kt`, `3dspeaker_*.onnx` |
| **Voice Activity Detection** | `AdaptiveSpeechDetector` | ✅ Implemented | `AdaptiveSpeechDetector.kt` |
| **Voice Conversation State Machine** | `VoiceConversationStateMachine` | ✅ Implemented | `VoiceConversationStateMachine.kt` |
| **Wake-word / Speech Barge-In** | `WakeWordService` | ✅ Implemented in the active service path; physical-device acoustic acceptance remains outstanding | `background/WakeWordService.kt`, `voice/VoiceAudioRecorder.kt`, `voice/AudioCaptureEffects.kt` |
| **Speech Task Manager** | `SpeechTaskManager` | ✅ Implemented | `SpeechTaskManager.kt` |
| **Speech Language Support (EN/BN/HI)** | `SpeechLanguageSupport` | ✅ Implemented | `SpeechLanguageSupport.kt` |
| **Romanized Bengali Support** | `RomanizedBengali` | ✅ Implemented | `RomanizedBengali.kt` |
| **Speech Text Sanitizer** | `SpeechTextSanitizer` | ✅ Implemented | `SpeechTextSanitizer.kt` |
| **Transcript Guard** | `TranscriptGuard` | ✅ Implemented | `TranscriptGuard.kt` |
| **Voice Timing Diagnostics** | `VoiceTimingDiagnostics` | ✅ Implemented | `VoiceTimingDiagnostics.kt` |
| **Voice Diagnostics** | `VoiceDiagnostics` | ✅ Implemented | `VoiceDiagnostics.kt` |
| **Assistant Speech Preferences** | `AssistantSpeechPreferences` | ✅ Implemented | `AssistantSpeechPreferences.kt` |
| **Follow-Up Window Policy** | `FollowUpWindowPolicy` | ✅ Implemented | `FollowUpWindowPolicy.kt` |
| **Command Completeness Validator** | `CommandCompletenessValidator` | ✅ Implemented | `CommandCompletenessValidator.kt` |
| **Voice Priority Control Parser** | `VoicePriorityControlParser` | ✅ Implemented | `VoicePriorityControlParser.kt` |
| **Audio Capture Effects** | `AudioCaptureEffects` | ✅ Implemented | `AudioCaptureEffects.kt` |
| **Fast System Speaker** | `FastSystemSpeaker` | ✅ Implemented | `FastSystemSpeaker.kt` |

**Assets:** `voice/piper/model.onnx`, `voice/piper/tokens.txt`, `voice/piper/espeak-ng-data/*`, `voice/whisper/encoder.int8.onnx`, `voice/whisper/decoder.int8.onnx`, `voice/whisper/tokens.txt`, `voice/kws/*.onnx`, `voice/kws/tokens.txt`, `voice/kws/aura_keywords.txt`, `voice/speaker/3dspeaker_*.onnx`

---

## 2. TELEPHONY & CALL HANDLING

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Call Screening Service** | `AuraCallScreeningService` | ✅ Implemented | `AuraCallScreeningService.kt` |
| **In-Call Service (Carrier Calls)** | `AuraInCallService` | ✅ Enabled; user must grant default-phone role and verify on device | `AuraInCallService.kt`, `AndroidManifest.xml` |
| **Call Registry (Bridge)** | `AuraCallRegistry` | ✅ Implemented | `AuraCallRegistry.kt` |
| **Call Action Receiver** | `AuraCallActionReceiver` | ✅ Implemented | `AuraCallActionReceiver.kt` |
| **Call Notifications** | `AuraCallNotifications` | ✅ Implemented | `AuraCallNotifications.kt` |
| **VoIP Call Manager** | `AuraVoipCallManager` | ✅ Implemented | `AuraVoipCallManager.kt` |
| **VoIP Foreground Service** | `AuraVoipForegroundService` | ✅ Implemented | `AuraVoipForegroundService.kt` |
| **VoIP Signaling Client** | `AuraVoipSignalingClient` | ✅ Implemented | `AuraVoipSignalingClient.kt` |
| **WebRTC Audio Peer** | `AuraWebRtcAudioPeer` | ✅ Implemented | `AuraWebRtcAudioPeer.kt` |
| **VoIP Models** | `AuraVoipModels` | ✅ Implemented | `AuraVoipModels.kt` |
| **VoIP Config Store** | `AuraVoipConfigStore` | ✅ Implemented | `AuraVoipConfigStore.kt` |
| **VoIP Card UI** | `AuraVoipCard` | ✅ Implemented | `AuraVoipCard.kt` |
| **Phone Activity UI** | `AuraPhoneActivity` | ✅ Implemented | `AuraPhoneActivity.kt` |
| **Carrier-call AI Assistant** | — | ⛔ Not supported: Android does not expose ordinary SIM-call audio to third-party apps; the false simulation was removed | `docs/AURA-ZERO-PAID-TELEPHONE-BUTLER.md` |
| **Call Screening Service** | — | ⛔ Not registered: carrier calls are passed to Android/owner; AI conversation is available only through AURA VoIP | `docs/AURA-ZERO-PAID-TELEPHONE-BUTLER.md` |
| **Missed Call Detector** | `MissedCallDetector` | ✅ Source implemented; device behavior requires verification | `MissedCallDetector.kt` |
| **Encrypted Call History** | `EncryptedCallHistoryStore` | ✅ Implemented | `EncryptedCallHistoryStore.kt` |
| **Call Models** | `AuraCallModels` | ✅ Implemented | `AuraCallModels.kt` |

**Permissions:** `CALL_PHONE`, `READ_PHONE_STATE`, `READ_CALL_LOG`, `ANSWER_PHONE_CALLS`, `BIND_INCALL_SERVICE`, `BIND_SCREENING_SERVICE`, `USE_FULL_SCREEN_INTENT`

---

## 3. AI PROVIDERS & CHAT

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Hybrid AI Router** | `HybridAiProvider` | ✅ Implemented | `HybridAiProvider.kt` |
| **Gemini AI Provider** | `GeminiAiProvider` | ✅ Implemented | `GeminiAiProvider.kt` |
| **Groq AI Provider** | `GroqAiProvider` | ✅ Implemented | `GroqAiProvider.kt` |
| **NVIDIA Nemotron Provider** | `NvidiaAiProvider` | ✅ Implemented | `NvidiaAiProvider.kt` |
| **NVIDIA Translation (Riva)** | `NvidiaTranslationProvider` | ✅ Implemented | `NvidiaTranslationProvider.kt` |
| **OpenAI-Compatible Provider** | `OpenAiCompatibleProvider` | ✅ Implemented | `OpenAiCompatibleProvider.kt` |
| **Local AI Provider (Ollama/vLLM)** | `OpenAiCompatibleProvider` (local) | ✅ Implemented | `HybridAiProvider.kt:29` |
| **Deep Research Provider** | `DeepResearchProvider` | ✅ Implemented | `DeepResearchProvider.kt` |
| **Keyless Live Info Provider** | `KeylessLiveInfoProvider` | ✅ Implemented | `KeylessLiveInfoProvider.kt` |
| **Earth2 Weather Provider** | `Earth2WeatherProvider` | ✅ Implemented | `Earth2WeatherProvider.kt` |
| **Free News Provider** | `FreeNewsProvider` | ✅ Implemented | `FreeNewsProvider.kt` |
| **Detailed News Provider** | `DetailedNewsProvider` | ✅ Implemented | `DetailedNewsProvider.kt` |
| **Private Vision Provider** | `PrivateVisionProvider` | ✅ Implemented | `PrivateVisionProvider.kt` |
| **Private Document Provider** | `PrivateDocumentProvider` | ✅ Implemented | `PrivateDocumentProvider.kt` |
| **Gemini Analyzer Provider** | `GeminiAnalyzerProvider` | ✅ Implemented | `GeminiAnalyzerProvider.kt` |
| **Groq Vision Client** | `GroqVisionClient` | ✅ Implemented | `GroqVisionClient.kt` |
| **NVIDIA Vision Client** | `NvidiaVisionClient` | ✅ Implemented | `NvidiaVisionClient.kt` |
| **NVIDIA Cosmos Video Client** | `NvidiaCosmosVideoClient` | ✅ Implemented | `NvidiaCosmosVideoClient.kt` |
| **NVIDIA Image Client** | `NvidiaImageClient` | ✅ Implemented | `NvidiaImageClient.kt` |
| **Nemotron Page Elements Client** | `NemotronPageElementsClient` | ✅ Implemented | `NemotronPageElementsClient.kt` |
| **Media Reasoner Client** | `MediaReasonerClient` | ✅ Implemented | `MediaReasonerClient.kt` |
| **YouTube Video Resolver** | `YouTubeVideoResolver` | ✅ Implemented | `YouTubeVideoResolver.kt` |
| **Structured Agent Provider** | `StructuredAgentProvider` | ✅ Implemented | `StructuredAgentProvider.kt` |
| **API Key Checker** | `ApiKeyChecker` | ✅ Implemented | `ApiKeyChecker.kt` |
| **Model Routing Key Store** | `ModelRoutingKeyStore` | ✅ Implemented | `ModelRoutingKeyStore.kt` |
| **NVIDIA Rules** | `NvidiaRules` | ✅ Implemented | `NvidiaRules.kt` |
| **Butler System Prompt** | `ButlerSystemPrompt` | ✅ Implemented | `ButlerSystemPrompt.kt` |
| **AI Response Formatter** | `AiResponseFormatter` | ✅ Implemented | `AiResponseFormatter.kt` |
| **Gemini Command Interpreter** | `GeminiCommandInterpreter` | ✅ Implemented | `GeminiCommandInterpreter.kt` |

**Provider Routing Order:** NVIDIA (if configured) → Local → Gemini → Groq (with fallback consent)

---

## 4. UNIFIED ANALYZER ENGINE

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Unified Analyzer Engine** | `UnifiedAnalyzerEngine` | ✅ Implemented | `UnifiedAnalyzerEngine.kt` |
| **Notification Analyzer** | `NotificationAnalyzer` | ✅ Implemented | `NotificationAnalyzer.kt` |
| **Notification Classifier** | `NotificationClassifier` | ✅ Implemented | `NotificationClassifier.kt` |
| **Notification Vault** | `NotificationVault` | ✅ Implemented | `NotificationVault.kt` |
| **Important Message Sentinel** | `ImportantMessageSentinel` | ✅ Implemented | `ImportantMessageSentinel.kt` |
| **Proactive Alert Manager** | `ProactiveAlertManager` | ✅ Implemented | `ProactiveAlertManager.kt` |
| **Notification Listener Service** | `AuraNotificationListenerService` | ✅ Implemented | `AuraNotificationListenerService.kt` |
| **Notification Access State** | `NotificationAccessState` | ✅ Implemented | `NotificationAccessState.kt` |
| **Analyzer Models** | `AnalyzerModels` | ✅ Implemented | `AnalyzerModels.kt` |
| **Screen Analysis** | `ImageInputReader` + `ScreenCaptureService` | ✅ Implemented | `ImageInputReader.kt`, `ScreenCaptureService.kt` |
| **Image Analysis** | `PrivateVisionProvider` + fallbacks | ✅ Implemented | `PrivateVisionProvider.kt` |
| **Document Analysis** | `PrivateDocumentProvider` + `DocumentInputReader` | ✅ Implemented | `PrivateDocumentProvider.kt`, `DocumentInputReader.kt` |
| **Song Identification** | `SongFinder` + system intent | ✅ Implemented | `SongFinder.kt` |
| **Chat Media Auto-Router** | `ChatMediaAutoRouter` | ✅ Implemented | `ChatMediaAutoRouter.kt` |
| **Image Routing** | `ImageRouting` | ✅ Implemented | `ImageRouting.kt` |
| **Image Generator** | `ImageGenerator` | ✅ Implemented | `ImageGenerator.kt` |
| **Image Settings** | `ImageSettings` | ✅ Implemented | `ImageSettings.kt` |

**Analyzer Channels:** WhatsApp, Gmail/Mail, Slack, Jira, Messaging (SMS/Telegram/Messenger)

---

## 5. BUTLER ENGINE & COMMAND EXECUTION

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Production Butler Engine** | `ProductionButlerEngine` | ✅ Implemented | `ProductionButlerEngine.kt` |
| **Local Butler Engine** | `LocalButlerEngine` | ✅ Implemented | `LocalButlerEngine.kt` |
| **Enhanced Butler Engine** | `EnhancedButlerEngine` | ✅ Implemented | `EnhancedButlerEngine.kt` |
| **Butler Persona** | `ButlerPersona` | ✅ Implemented | `ButlerPersona.kt` |
| **Command Normalizer** | `CommandNormalizer` | ✅ Implemented | `CommandNormalizer.kt` |
| **Action Executor** | `ActionExecutor` | ✅ Implemented | `ActionExecutor.kt` |
| **Action Safety Policy** | `ActionSafetyPolicy` | ✅ Implemented | `ActionSafetyPolicy.kt` |
| **Direct Action Policy** | `DirectActionPolicy` | ✅ Implemented | `DirectActionPolicy.kt` |
| **Device Command Engine** | `DeviceCommandEngine` | ✅ Implemented | `DeviceCommandEngine.kt` |
| **Multilingual Command Bridge** | `MultilingualCommandBridge` | ✅ Implemented | `MultilingualCommandBridge.kt` |
| **News Command Engine** | `NewsCommandEngine` | ✅ Implemented | `NewsCommandEngine.kt` |
| **News Command Parsing** | `NewsCommandParsing` | ✅ Implemented | `NewsCommandParsing.kt` |
| **YouTube Autoplay Engine** | `YouTubeAutoplayEngine` | ✅ Implemented | `YouTubeAutoplayEngine.kt` |
| **Safe Calculator** | `SafeCalculator` | ✅ Implemented | `SafeCalculator.kt` |
| **Forecast Day Parser** | `ForecastDayParser` | ✅ Implemented | `ForecastDayParser.kt` |

**Action Kinds:** `OPEN_APP`, `OPEN_SYSTEM_SETTING`, `SEND_MESSAGE`, `MAKE_CALL`, `SET_REMINDER`, `ANALYZE_SCREEN`, `ANALYZE_IMAGE`, `IDENTIFY_SONG`, `PLAY_MEDIA`, `SEARCH_WEB`, `GENERATE_IMAGE`, `GENERATE_VIDEO`, `TRANSLATE`, `CALCULATE`, `CREATE_PLAN`, `EXECUTE_PLAN`, `LOG_EXPENSE`, `ADD_SHOPPING_ITEM`

---

## 6. MEMORY & KNOWLEDGE

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Semantic Memory** | `SemanticMemory` | ✅ Implemented | `SemanticMemory.kt` |
| **Private Memory Store** | `PrivateMemoryStore` | ✅ Implemented | `PrivateMemoryStore.kt` |
| **Temporal Memory Store** | `TemporalMemoryStore` | ✅ Implemented | `TemporalMemoryStore.kt` |
| **Hybrid Retrieval Scorer** | `HybridRetrievalScorer` | ✅ Implemented | `HybridRetrievalScorer.kt` |
| **ONNX Sentence Embedding** | `OnnxSentenceEmbeddingProvider` | ✅ Implemented | `OnnxSentenceEmbeddingProvider.kt` |
| **Embedding Model Download** | `EmbeddingModelDownloadWorker` | ✅ Implemented | `EmbeddingModelDownloadWorker.kt` |
| **Encrypted Semantic Persistence** | `EncryptedSemanticMemoryPersistence` | ✅ Implemented | `EncryptedSemanticMemoryPersistence.kt` |
| **Memory Store Persistence** | Room + EncryptedSharedPreferences | ✅ Implemented | `PrivateMemoryStore.kt` |

---

## 7. PLANNING & TASK EXECUTION

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Task Planner** | `TaskPlanner` | ✅ Implemented | `TaskPlanner.kt` |
| **Production Task Executor** | `ProductionTaskExecutor` | ✅ Implemented | `ProductionTaskExecutor.kt` |
| **Android Planning Runtime** | `AndroidPlanningRuntime` | ✅ Implemented | `AndroidPlanningRuntime.kt` |
| **Encrypted Plan Store** | `EncryptedPlanStorePersistence` | ✅ Implemented | `EncryptedPlanStorePersistence.kt` |

---

## 8. INTELLIGENCE & PROACTIVE

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Proactive Engine** | `ProactiveEngine` | ✅ Implemented | `ProactiveEngine.kt` |
| **Reasoning Engine** | `ReasoningEngine` | ✅ Implemented | `ReasoningEngine.kt` |
| **Intelligence Coordinator** | `IntelligenceCoordinator` | ✅ Implemented | `IntelligenceCoordinator.kt` |
| **Proactive Agent Worker** | `ProactiveAgentWorker` | ✅ Implemented | `ProactiveAgentWorker.kt` |
| **Android Proactive Scheduler** | `AndroidProactiveScheduler` | ✅ Implemented | `AndroidProactiveScheduler.kt` |
| **Android Proactive Context Provider** | `AndroidProactiveContextProvider` | ✅ Implemented | `AndroidProactiveContextProvider.kt` |
| **Android Proactive Action Handler** | `AndroidProactiveActionHandler` | ✅ Implemented | `AndroidProactiveActionHandler.kt` |
| **Encrypted Proactive Persistence** | `EncryptedProactivePersistence` | ✅ Implemented | `EncryptedProactivePersistence.kt` |

---

## 9. CREATIVE TOOLS (IMAGE/VIDEO/DOCUMENT)

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Image Generation** | `ImageGenerator` + `NvidiaImageClient`/`GroqVisionClient` | ✅ Implemented | `ImageGenerator.kt`, `NvidiaImageClient.kt` |
| **Image Editing** | `NvidiaImageClient` (edit) | ✅ Implemented | `NvidiaImageClient.kt` |
| **Video Generation (Cosmos)** | `NvidiaCosmosVideoClient` | ✅ Implemented | `NvidiaCosmosVideoClient.kt` |
| **Video Analysis** | `MediaReasonerClient` + Cosmos/Gemini | ✅ Implemented | `MediaReasonerClient.kt` |
| **PDF to JPG/PNG** | `DocumentInputReader` + `FileTools` | ✅ Implemented | `DocumentInputReader.kt`, `FileTools.kt` |
| **Document Layout Analysis** | `NemotronPageElementsClient` | ✅ Implemented | `NemotronPageElementsClient.kt` |
| **Image Studio Sheet** | `ImageStudioSheet` | ✅ Implemented | `ImageStudioSheet.kt` |
| **Media Doc Studio Sheet** | `MediaDocStudioSheet` | ✅ Implemented | `MediaDocStudioSheet.kt` |
| **Cosmos Video Studio Sheet** | `CosmosVideoStudioSheet` | ✅ Implemented | `CosmosVideoStudioSheet.kt` |
| **File Tools Sheet** | `FileToolsSheet` | ✅ Implemented | `FileToolsSheet.kt` |
| **MP4 Container Validator** | `Mp4ContainerValidator` | ✅ Implemented | `Mp4ContainerValidator.kt` |
| **Image Routing (Auto)** | `ImageRouting` + `ChatMediaAutoRouter` | ✅ Implemented | `ImageRouting.kt`, `ChatMediaAutoRouter.kt` |

---

## 10. SYSTEM & RUNTIME

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Aura Application** | `AuraApplication` | ✅ Implemented | `AuraApplication.kt` |
| **Aura Runtime State** | `AuraRuntimeState` | ✅ Implemented | `AuraRuntimeState.kt` |
| **Adaptive Resource Governor** | `AdaptiveResourceGovernor` | ✅ Implemented | `AdaptiveResourceGovernor.kt` |
| **Capability Policy** | `CapabilityPolicy` | ✅ Implemented | `CapabilityPolicy.kt` |
| **Coroutine Safety** | `CoroutineSafety` | ✅ Implemented | `CoroutineSafety.kt` |
| **Local Crash Journal** | `LocalCrashJournal` | ✅ Implemented | `LocalCrashJournal.kt` |
| **Local Endpoint Classifier** | `LocalEndpointClassifier` | ✅ Implemented | `LocalEndpointClassifier.kt` |
| **Production Intent Router** | `ProductionIntentRouter` | ✅ Implemented | `ProductionIntentRouter.kt` |
| **Prompt Injection Guard** | `PromptInjectionGuard` | ✅ Implemented | `PromptInjectionGuard.kt` |
| **Response Quality Gate** | `ResponseQualityGate` | ✅ Implemented | `ResponseQualityGate.kt` |
| **Secret Redactor** | `SecretRedactor` | ✅ Implemented | `SecretRedactor.kt` |
| **Student Budget Config** | `StudentBudgetConfig` | ✅ Implemented | `StudentBudgetConfig.kt` |
| **Student Budget Policy** | `StudentBudgetPolicy` | ✅ Implemented | `StudentBudgetPolicy.kt` |
| **Student Budget Guard** | `StudentBudgetGuard` | ✅ Implemented | `StudentBudgetGuard.kt` |
| **Safe Endpoint Validator** | `SafeEndpointValidator` | ✅ Implemented | `SafeEndpointValidator.kt` |
| **Remote Config** | `RemoteConfig` | ✅ Implemented | `RemoteConfig.kt` |
| **AiWorkload Enum** | `AiWorkload` | ✅ Implemented | `AiWorkload.kt` |
| **Execution Mode/Policy** | `ExecutionMode`, `ExecutionPolicy` | ✅ Implemented | `ExecutionMode.kt`, `ExecutionPolicy.kt` |
| **Operating Mode** | `OperatingMode` | ✅ Implemented | `OperatingMode.kt` |

---

## 11. MAINTENANCE & DIAGNOSTICS

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Maintenance Diagnostics** | `MaintenanceDiagnostics` | ✅ Implemented | `MaintenanceDiagnostics.kt` |
| **Device Health Manager** | `DeviceHealthManager` | ✅ Implemented | `DeviceHealthManager.kt` |
| **Device Security Audit** | `DeviceSecurityAudit` | ✅ Implemented | `DeviceSecurityAudit.kt` |
| **Attachment Safety Inspector** | `AttachmentSafetyInspector` | ✅ Implemented | `AttachmentSafetyInspector.kt` |
| **Cache Cleaner** | `CacheCleaner` | ✅ Implemented | `CacheCleaner.kt` |
| **Link Safety Checker** | `LinkSafetyChecker` | ✅ Implemented | `LinkSafetyChecker.kt` |
| **Link Safety Monitor** | `LinkSafetyMonitor` | ✅ Implemented | `LinkSafetyMonitor.kt` |
| **Thermal Workload Guard** | `ThermalWorkloadGuard` | ✅ Implemented | `ThermalWorkloadGuard.kt` |
| **Diagnostic Report Writer** | `DiagnosticReportWriter` | ✅ Implemented | `DiagnosticReportWriter.kt` |
| **Aura Doctor** | `AuraDoctor` | ✅ Implemented | `AuraDoctor.kt` |

---

## 12. SECURITY & PRIVACY

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Secure Store (Encrypted Prefs)** | `SecureStore` | ✅ Implemented | `SecureStore.kt` |
| **Encrypted Prefs Recovery** | `EncryptedPrefsRecovery` | ✅ Implemented | `EncryptedPrefsRecovery.kt` |
| **Owner Voice Guard** | `OwnerVoiceGuard` | ✅ Implemented | `OwnerVoiceGuard.kt` |
| **Privacy Center UI** | `PrivacyCenter` | ✅ Implemented | `PrivacyCenter.kt` |
| **Action Audit Log** | `ActionAuditLog` | ✅ Implemented | `ActionAuditLog.kt` |

---

## 13. BUTLER FEATURES (v0.18+)

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Daily Briefing** | `DailyBriefing` | ✅ Implemented | `DailyBriefing.kt` |
| **Meeting Prep** | `MeetingPrep` | ✅ Implemented | `MeetingPrep.kt` |
| **Smart Suggestions** | `SmartSuggestions` | ✅ Implemented | `SmartSuggestions.kt` |
| **Expense Tracker** | `ExpenseTracker` | ✅ Implemented | `ExpenseTracker.kt` |
| **Voice Notes** | `VoiceNotes` | ✅ Implemented | `VoiceNotes.kt` |

---

## 14. CHAT & UI

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Chat Thread Repository** | `ChatThreadRepository` | ✅ Implemented | `ChatThreadRepository.kt` |
| **Chat Text** | `ChatText` | ✅ Implemented | `ChatText.kt` |
| **Butler ViewModel** | `ButlerViewModel` | ✅ Implemented | `ButlerViewModel.kt` |
| **Main Activity** | `MainActivity` | ✅ Implemented | `MainActivity.kt` |
| **Aura App (Compose Root)** | `AuraApp` | ✅ Implemented | `AuraApp.kt` |
| **Butler Screen** | `ButlerScreen` | ✅ Implemented | `ButlerScreen.kt` |
| **Chat Hub** | `ChatHub` | ✅ Implemented | `ChatHub.kt` |
| **Analyzer Screen** | `AnalyzerScreen` | ✅ Implemented | `AnalyzerScreen.kt` |
| **Settings Screen** | `SettingsScreen` | ✅ Implemented | `SettingsScreen.kt` |
| **Maintenance Screen** | `MaintenanceScreen` | ✅ Implemented | `MaintenanceScreen.kt` |
| **Memory Screen** | `MemoryScreen` | ✅ Implemented | `MemoryScreen.kt` |
| **Plans Screen** | `PlansScreen` | ✅ Implemented | `PlansScreen.kt` |
| **Call History Screen** | `CallHistoryScreen` | ✅ Implemented | `CallHistoryScreen.kt` |
| **Model Routing Keys Card** | `ModelRoutingKeysCard` | ✅ Implemented | `ModelRoutingKeysCard.kt` |
| **Chat Route Badge** | `ChatRouteBadge` | ✅ Implemented | `ChatRouteBadge.kt` |
| **Common Components** | `CommonComponents` | ✅ Implemented | `CommonComponents.kt` |
| **Glass Components** | `AuraBackdrop`, `GlassSurface`, `Tilt3D` | ✅ Implemented | `AuraBackdrop.kt`, `GlassSurface.kt`, `Tilt3D.kt` |
| **Theme** | `Theme` | ✅ Implemented | `Theme.kt` |

---

## 15. BACKGROUND & WORKERS

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Wake Word Service** | `WakeWordService` | ✅ Implemented | `WakeWordService.kt` |
| **Background Command Processor** | `BackgroundCommandProcessor` | ✅ Implemented | `BackgroundCommandProcessor.kt` |
| **Analyzer Digest Worker** | `AnalyzerDigestWorker` | ✅ Implemented | `AnalyzerDigestWorker.kt` |
| **Reminder Worker** | `ReminderWorker` | ✅ Implemented | `ReminderWorker.kt` |
| **Proactive Agent Worker** | `ProactiveAgentWorker` | ✅ Implemented | `ProactiveAgentWorker.kt` |
| **Embedding Model Download Worker** | `EmbeddingModelDownloadWorker` | ✅ Implemented | `EmbeddingModelDownloadWorker.kt` |

---

## 16. WEB & SEARCH

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Deep Think** | `DeepThink` | ✅ Implemented | `DeepThink.kt` |
| **Web Search** | `WebSearch` | ✅ Implemented | `WebSearch.kt` |
| **Web Ranking** | `WebRanking` | ✅ Implemented | `WebRanking.kt` |

---

## 17. FILE TOOLS

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **File Math** | `FileMath` | ✅ Implemented | `FileMath.kt` |
| **File Tools** | `FileTools` | ✅ Implemented | `FileTools.kt` |

---

## 18. MODELS & DATA

| Feature | Class/Component | Status | Key Files |
|---------|----------------|--------|-----------|
| **Models** | `Models` | ✅ Implemented | `Models.kt` |
| **Butler Settings** | `ButlerSettings` | ✅ Implemented | `ButlerSettings.kt` (in Models.kt) |
| **Conversation Context** | `ConversationContext` | ✅ Implemented | `ConversationContext.kt` |
| **Chat Message** | `ChatMessage` | ✅ Implemented | `ChatMessage.kt` |
| **Memory Item** | `MemoryItem` | ✅ Implemented | `MemoryItem.kt` |
| **Reminder Item** | `ReminderItem` | ✅ Implemented | `ReminderItem.kt` |
| **Action History Item** | `ActionHistoryItem` | ✅ Implemented | `ActionHistoryItem.kt` |
| **Butler Action** | `ButlerAction` | ✅ Implemented | `ButlerAction.kt` |
| **Butler Reply** | `ButlerReply` | ✅ Implemented | `ButlerReply.kt` |
| **Action Kind/Risk** | `ActionKind`, `ActionRisk` | ✅ Implemented | `Models.kt` |
| **Sender Enum** | `Sender` | ✅ Implemented | `Models.kt` |
| **App Tab Enum** | `AppTab` | ✅ Implemented | `Models.kt` |
| **Aura UI State** | `AuraUiState` | ✅ Implemented | `AuraUiState.kt` |
| **Intelligence Mode** | `IntelligenceMode` | ✅ Implemented | `Models.kt` |

---

## SUMMARY STATISTICS

| Category | Count |
|----------|-------|
| **Voice & Speech** | 19 |
| **Telephony & Calls** | 18 |
| **AI Providers & Chat** | 28 |
| **Unified Analyzer** | 18 |
| **Butler Engine** | 15 |
| **Memory & Knowledge** | 8 |
| **Planning & Tasks** | 4 |
| **Intelligence & Proactive** | 8 |
| **Creative Tools** | 13 |
| **System & Runtime** | 18 |
| **Maintenance & Diagnostics** | 10 |
| **Security & Privacy** | 5 |
| **Butler Features** | 5 |
| **Chat & UI** | 20 |
| **Background Workers** | 6 |
| **Web & Search** | 3 |
| **File Tools** | 2 |
| **Models & Data** | 18 |
| **TOTAL FEATURES** | **236+** |

---

## KNOWN ISSUES (rechecked against current source on 2026-12-19)

| Issue / area | Current source status | Remaining verification or work |
|--------------|-----------------------|--------------------------------|
| Carrier InCallService disabled | Resolved in source: `AuraInCallService` is enabled in the manifest. | User must explicitly grant the Android default-phone role and validate on the target handset. |
| Voice runtime not auto-initialized | Resolved in source: `AuraApplication.onCreate()` calls `AuraVoiceRuntime.initialize(this)`. | Provision the required offline model assets and validate microphone/AEC/TTS behavior on-device. |
| Analyzer silent failures | Partially addressed: notification, screen/image, and vision-provider gates return user-facing guidance. | Verify permission revocation, missing assets, provider quotas, and live-provider errors on device. |
| Keystore recovery and API-key persistence | Recovery preserves encrypted data, uses memory-only fallback, and persists a recovery notice in a separate DataStore. | Simulate Keystore loss/recovery and verify key persistence across a real device restart. |
| Unified self-diagnostics | Partial: `MaintenanceDiagnostics` has device, chat, vision, specialist, and PDF/file checks; `MaintenanceScreen` can run and save the combined report. | A registry-backed per-feature health contract and safe per-feature auto-repair are not implemented. |
| UI/UX design system | Partial: Material 3 and reusable glass UI components exist. | The planned shared spacing/typography/component token library and full screen migration are not complete. |
| Carrier-call AI assistant and automatic SIM answer | Unsupported and deliberately not implemented. The simulated 27-second answer/record/transcribe path has been removed. | Use the native call screen for owner-controlled SIM calls; use AURA's separate VoIP service for AI speech conversations. |


**Barge-in implementation note (20 Dec 2026):** the unused duplicate `FullDuplexBargeInManager` class and its tests have been removed. Repository source search found no production call sites; its tests exercised copied helper logic and value objects rather than a running recording session. The active wake-word/TTS interruption implementation is `WakeWordService`, which performs a runtime microphone permission check, starts the recorder, attaches optional AEC/NoiseSuppressor effects, captures speech with VAD, and serializes Whisper use. This confirms source wiring only; real-device AEC, echo rejection, latency and Bengali/English command quality still require handset acceptance.
