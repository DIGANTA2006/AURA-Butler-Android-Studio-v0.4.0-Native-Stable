# Comprehensive Feature Fix & Self-Diagnostics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix all broken core features (calls, voice, analyzer, API persistence), add a comprehensive self-diagnostic system that validates every feature and auto-configures API keys, and polish the UI/UX to be clean and professional.

**Architecture:** Four parallel workstreams: (1) Core feature fixes — manifest, voice init, call service; (2) Self-diagnostic engine — feature registry, health checks, API key validator; (3) Settings/API persistence — Keystore recovery, auto-migration; (4) UI/UX overhaul — unified design system, component library, clean layouts.

**Tech Stack:** Kotlin, Jetpack Compose, Room, ONNX Runtime (Sherpa), Android Telecom, EncryptedSharedPreferences, Coroutines/Flow

**Spec:** This plan addresses the root causes identified in systematic debugging of logcat and codebase analysis.

## Global Constraints

- minSdk 26, targetSdk 36, compileSdk 36, Kotlin 2.2+, Compose BOM 2025.10.01
- All voice models bundled in assets (voice/piper/, voice/whisper/, voice/kws/, voice/speaker/) — no downloads
- EncryptedSharedPreferences with Android Keystore (AES256_GCM/AES256_SIV) — fallback to memory-only if Keystore unavailable
- No network calls in DEVICE_ONLY operating mode
- All diagnostics run off main thread (Dispatchers.IO)
- Feature registry is the single source of truth for what exists and its health status
- UI uses Material3 + custom glass components (AuraBackdrop, GlassSurface, Tilt3D)

## Review Focus

| Input / Condition | Expected Behavior |
|-------------------|-------------------|
| Keystore unavailable (factory reset, OS update) | App detects, shows persistent warning, preserves encrypted file, allows re-entry of keys |
| Notification Access not granted | Analyzer shows clear action button to open settings; doesn't crash |
| No API keys configured | Self-diagnostics reports exactly which provider needs which key; chat still works locally |
| InCallService disabled in manifest | Carrier calls can't be controlled; VoIP still works |
| Voice models missing from assets | Voice test fails with clear error pointing to build/assets issue |
| User taps "Run All Diagnostics" | Every feature tested, results saved to Downloads/Butler/Reports with PASS/FAIL per feature |
| API key in wrong field (e.g., NVIDIA key in Gemini slot) | Auto-detects via format validation, offers to move to correct slot |
| Thermal throttle active | WakeWordService pauses, voice tests skip, UI shows thermal badge |

---

### Task 1: Fix InCallService Manifest & Enable Call Control

**Files:**
- Modify: `android/app/src/main/AndroidManifest.xml:108-119`
- Test: Manual verification via ADB `dumpsys telecom`

**Interfaces:**
- Consumes: Existing AuraInCallService implementation
- Produces: Enabled InCallService that can answer/reject/disconnect calls

- [ ] **Step 1.1: Enable InCallService in manifest**

```xml
<!-- Change line 112 from android:enabled="false" to android:enabled="true" -->
<service
    android:name=".telephony.AuraInCallService"
    android:enabled="true"
    android:permission="android.permission.BIND_INCALL_SERVICE"
    android:exported="true">
```

- [ ] **Step 1.2: Verify Telecom registration**

Run: `adb shell dumpsys telecom | grep -A5 "InCallService"`
Expected: `in.diganta.aurabutler/.telephony.AuraInCallService` listed as available

- [ ] **Step 1.3: Add call state monitoring to LocalCallAssistant**

Modify: `android/app/src/main/java/in/diganta/aurabutler/telephony/LocalCallAssistant.kt:562-572`
Replace `Thread.sleep()` simulation with real `TelecomManager` call state listener

- [ ] **Step 1.4: Test call answer/reject from notification**

Run: Place test call → Verify AURA notification appears → Tap Answer/Reject → Call state changes

---

### Task 2: Ensure AuraVoiceRuntime Initialization at App Startup

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/AuraApplication.kt`
- Test: Voice test from Maintenance screen

**Interfaces:**
- Consumes: `AuraVoiceRuntime.initialize(context)`
- Produces: Voice system ready before first use

- [ ] **Step 2.1: Add initialization to AuraApplication.onCreate()**

```kotlin
override fun onCreate() {
    super.onCreate()
    AuraVoiceRuntime.initialize(this)
    // ... existing code
}
```

- [ ] **Step 2.2: Add lazy initialization guard in VoiceManager/PiperSpeaker**

Modify: `VoiceManager.kt:31` and `PiperSpeaker.kt:56` — check `::appContext.isInitialized` before use

- [ ] **Step 2.3: Verify voice test passes**

Run: Open Maintenance screen → Tap "Test offline speech" → Expect "PASS | Piper generated and played the test phrase."

---

### Task 3: Fix Analyzer Feature Gates & Settings Validation

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/analyzer/UnifiedAnalyzerEngine.kt:88-107, 169-194, 196-225`
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ButlerViewModel.kt:1100-1101` (refreshAnalyzerStatus)

**Interfaces:**
- Consumes: `ButlerSettings` (analyzerEnabled, screenAnalysisEnabled, notificationCaptureEnabled)
- Produces: Clear user guidance when features disabled; no silent failures

- [ ] **Step 3.1: Add comprehensive pre-flight checks in UnifiedAnalyzerEngine**

Each feature entry point validates all required settings + permissions + API keys
Returns actionable `ButlerReply` with `ActionKind.OPEN_SYSTEM_SETTING` when needed

- [ ] **Step 3.2: Enhance refreshAnalyzerStatus to check all dependencies**

```kotlin
// Check: analyzerEnabled, notificationAccessGranted, screenAnalysisEnabled, 
// at least one vision provider configured, notificationCaptureEnabled
```

- [ ] **Step 3.3: Test each analyzer path with missing requirements**

Verify: notification summary without access → opens settings; image analysis without screenAnalysisEnabled → explains how to enable; etc.

---

### Task 4: Keystore Recovery & API Key Persistence Hardening

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/data/SecureStore.kt:845-880`
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/SettingsScreen.kt` (add persistent warning banner)
- Create: `android/app/src/main/java/in/diganta/aurabutler/data/ApiKeyValidator.kt` (new)

**Interfaces:**
- Consumes: `EncryptedSharedPreferences`, `MasterKey`
- Produces: Persistent warning UI, auto-migration on Keystore recovery, API key format validation

- [ ] **Step 4.1: Make recovery notice persistent across restarts**

Store `recoveryNotice` in a separate non-encrypted pref (or DataStore) so it survives process death

- [ ] **Step 4.2: Add Settings screen banner when Keystore unavailable**

Red banner: "⚠️ Encrypted storage locked — API keys won't persist. Tap to diagnose." → opens diagnostic

- [ ] **Step 4.3: Create ApiKeyValidator with format detection**

```kotlin
object ApiKeyValidator {
    fun validateAndSuggest(key: String, currentField: String): ValidationResult {
        // Gemini: "AIza..." or 39+ chars
        // Groq: "gsk_..." 
        // NVIDIA: "nvapi-..." or 56+ chars
        // OpenAI: "sk-..." or "sk-proj-..."
        // Returns: { isValid, detectedProvider, suggestedField, error }
    }
}
```

- [ ] **Step 4.4: Auto-suggest key migration in Settings**

When user saves key, run validator → if mismatch, show dialog: "This looks like a NVIDIA key. Move to NVIDIA API Key field?"

- [ ] **Step 4.5: Test Keystore failure simulation**

Run: `adb shell pm clear com.android.keychain` → restart app → verify warning appears → re-enter keys → verify persistence after reboot

---

### Task 5: Build Feature Registry & Self-Diagnostic Engine

**Files:**
- Create: `android/app/src/main/java/in/diganta/aurabutler/maintenance/FeatureRegistry.kt` (new)
- Create: `android/app/src/main/java/in/diganta/aurabutler/maintenance/SelfDiagnosticsEngine.kt` (new)
- Create: `android/app/src/main/java/in/diganta/aurabutler/maintenance/FeatureHealthCheck.kt` (new)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/MaintenanceScreen.kt` (integrate new engine)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/maintenance/MaintenanceDiagnostics.kt` (delegate to new engine)

**Interfaces:**
- Consumes: All feature implementations, `ButlerSettings`, `Context`
- Produces: `FeatureHealthReport` with per-feature PASS/FAIL/WARN, auto-fix actions

- [ ] **Step 5.1: Define FeatureRegistry with all 25+ features**

```kotlin
enum class Feature {
    // Voice
    WAKE_WORD, VOICE_INPUT, VOICE_OUTPUT, SPEAKER_VERIFICATION,
    // Calls
    CALL_SCREENING, INCALL_SERVICE, VOIP_CALLS, MISSED_CALL_DETECTION,
    // Analyzer
    NOTIFICATION_ANALYSIS, SCREEN_ANALYSIS, IMAGE_ANALYSIS, SONG_IDENTIFICATION,
    // AI Providers
    GEMINI_CHAT, GROQ_CHAT, NVIDIA_NEMOTRON, LOCAL_OPENAI_COMPATIBLE,
    // Vision
    GEMINI_VISION, GROQ_VISION, NVIDIA_VISION, PRIVATE_VISION_QWEN,
    // Research
    DEEP_RESEARCH, LITE_RESEARCH, KEYLESS_NEWS,
    // Memory
    SEMANTIC_MEMORY, TEMPORAL_MEMORY, PRIVATE_MEMORY,
    // Creative
    IMAGE_GENERATION, VIDEO_GENERATION, PDF_TO_IMAGE,
    // System
    PROACTIVE_SUGGESTIONS, REMINDERS, EXPENSE_TRACKER
}

data class FeatureSpec(
    val feature: Feature,
    val displayName: String,
    val category: Category,
    val requiredSettings: List<SettingRequirement>,
    val requiredPermissions: List<String>,
    val requiredApiKeys: List<ApiKeyRequirement>,
    val requiredAssets: List<String>,
    val healthCheck: suspend (Context, ButlerSettings) -> FeatureHealthResult
)
```

- [ ] **Step 5.2: Implement health check for each feature**

Each check returns `FeatureHealthResult(status: PASS/FAIL/WARN, message, autoFixAction?)`
- `autoFixAction`: `OPEN_SETTINGS`, `ENABLE_FEATURE`, `SET_API_KEY`, `GRANT_PERMISSION`, `DOWNLOAD_ASSET`

- [ ] **Step 5.3: Build SelfDiagnosticsEngine.runFullSuite()**

```kotlin
suspend fun runFullSuite(context: Context, settings: ButlerSettings): FullDiagnosticReport {
    val results = FeatureRegistry.all.map { spec ->
        spec.feature to spec.healthCheck(context, settings)
    }
    return FullDiagnosticReport(results, timestamp, deviceInfo)
}
```

- [ ] **Step 5.4: Add "Run All Diagnostics" button in MaintenanceScreen**

Shows progress per feature → saves report to Downloads/Butler/Reports → displays summary with expandable details

- [ ] **Step 5.5: Add API key validation to each provider's health check**

Uses `ApiKeyValidator` to detect misplaced keys → auto-fix suggests moving to correct field

---

### Task 6: UI/UX Overhaul — Design System & Clean Layouts

**Files:**
- Create: `android/app/src/main/java/in/diganta/aurabutler/ui/design/AuraDesignSystem.kt` (new)
- Create: `android/app/src/main/java/in/diganta/aurabutler/ui/components/AuraComponents.kt` (new)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/theme/Theme.kt` (refine colors, typography)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/SettingsScreen.kt` (apply design system)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/MaintenanceScreen.kt` (apply design system)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/ButlerScreen.kt` (apply design system)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/AnalyzerScreen.kt` (apply design system)
- Modify: `android/app/src/main/java/in/diganta/aurabutler/ui/ChatHub.kt` (apply design system)

**Interfaces:**
- Consumes: Material3 theming, custom glass components
- Produces: Consistent spacing, elevation, color roles, component library

- [ ] **Step 6.1: Define AuraDesignSystem tokens**

```kotlin
object AuraSpacing { val xs=4.dp, sm=8.dp, md=16.dp, lg=24.dp, xl=32.dp }
object AuraElevation { val card=4.dp, raised=8.dp, overlay=16.dp }
object AuraBorderRadius { val sm=8.dp, md=12.dp, lg=16.dp, full=999.dp }
object AuraColors extends Material3 color roles with semantic aliases
```

- [ ] **Step 6.2: Build reusable component library**

`AuraCard`, `AuraSection`, `AuraSwitchRow`, `AuraTextField`, `AuraButton`, `AuraChip`, `AuraStatusBadge`, `AuraProgressCard`, `AuraExpandableSection`

- [ ] **Step 6.3: Refactor SettingsScreen using AuraComponents**

Group into clear sections: Voice, AI Providers, Analyzer, Calls, Privacy, Advanced
Each section: header → description → toggles → key fields → test buttons

- [ ] **Step 6.4: Refactor MaintenanceScreen using AuraComponents**

Tabs: Overview | Diagnostics | Security | Voice | Storage | Advanced
Each tab uses `AuraSection` with consistent layout

- [ ] **Step 6.5: Refactor ButlerScreen & ChatHub**

Clean chat bubbles, consistent avatar/name/timestamp, smooth animations
Input bar: mic, attach, send with proper states

- [ ] **Step 6.6: Refactor AnalyzerScreen**

Tabbed: Notifications | Screen | Image | Song
Each tab: clear empty state, progress indicator, result card

- [ ] **Step 6.7: Add dark/light theme polish**

Verify all components in both themes; fix contrast issues; test with system font scaling

---

### Task 7: Integration Testing & Verification

**Files:**
- Test: `android/app/src/androidTest/java/in/diganta/aurabutler/FullFeatureDiagnosticsTest.kt` (new)
- Test: `android/app/src/test/java/in/diganta/aurabutler/maintenance/SelfDiagnosticsEngineTest.kt` (new)

**Interfaces:**
- Consumes: All implemented features
- Produces: Verified working system

- [ ] **Step 7.1: Write unit tests for ApiKeyValidator**

Test all provider key formats, misplaced key detection, edge cases

- [ ] **Step 7.2: Write unit tests for FeatureRegistry health checks**

Mock settings/permissions → verify PASS/FAIL/WARN logic

- [ ] **Step 7.3: Run full diagnostics on device**

Connect vivo 1901 → Run "Run All Diagnostics" → Verify report covers all 25+ features

- [ ] **Step 7.4: Test API key persistence across reboot**

Enter all keys → Reboot device → Open Settings → Verify all keys present

- [ ] **Step 7.5: Test call flow end-to-end**

Enable InCallService → Place call → Verify AURA notification → Answer/Reject → Check call log

- [ ] **Step 7.6: Test voice pipeline**

Wake word → Voice input → Local processing → TTS output → Verify audio plays

---

## Execution Order

| Phase | Tasks | Parallel? |
|-------|-------|-----------|
| 1 | Tasks 1, 2, 4 | Yes (independent files) |
| 2 | Task 3 | After 1,2 |
| 3 | Task 5 | After 4 (needs ApiKeyValidator) |
| 4 | Task 6 | Can start anytime |
| 5 | Task 7 | After all above |

## Estimated Effort

- Tasks 1-2: ~2 hours (small targeted fixes)
- Task 3: ~3 hours (analyzer gates)
- Task 4: ~4 hours (Keystore + validator + UI)
- Task 5: ~8 hours (registry + 25 health checks + engine)
- Task 6: ~10 hours (design system + 6 screen refactors)
- Task 7: ~4 hours (tests + device verification)

**Total: ~31 hours** — recommend subagent-driven for Tasks 5-6 (independent components), native for Tasks 1-4.

---

**Plan complete and saved to `docs/superpowers/plans/2026-12-19-comprehensive-feature-fix-and-self-diagnostics.md`. Please review the plan. Which execution approach would you prefer?**

- **Subagent-driven** - A fresh subagent implements each task and a fresh reviewer checks it before the next one starts, then a whole-branch review at the end. Most thorough; costs a fresh context per task and per review.
- **Native** - I implement every task myself in this session, the way this harness runs work, then one fresh reviewer on the most capable model checks the whole branch. Cheapest and fastest; no independent review until the end.

**For this plan I recommend Subagent-driven for Tasks 5-6 (large independent components) and Native for Tasks 1-4 (small targeted fixes), because Tasks 5-6 have many independent health checks and UI components that benefit from parallel isolated implementation. Does the plan capture what you want, and which approach should we use?**