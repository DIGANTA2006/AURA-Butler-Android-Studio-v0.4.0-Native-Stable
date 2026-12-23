# Phase 0: Call Receive Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement call receive with NOTIFY_ONLY (default) and AUTO_ANSWER_SILENT call modes, a plain-Kotlin state machine (no Android imports), and unit tests covering normal connect, no-OFFHOOK timeout, SecurityException, caller hangup while ringing, manual answer, and NOTIFY_ONLY never answering.

**Architecture:** A pure-Kotlin `CallReceiveStateMachine` drives states RINGING → ANSWER_REQUESTED → CONNECTED → ENDED (or ANSWER_FAILED / MANUAL_ANSWER / ENDED_UNANSWERED). `CallAssistantEngine` consults it on every telephony event; CONNECTED is reached only when OFFHOOK arrives within 4 seconds of the accept request. In NOTIFY_ONLY the engine never calls `acceptRingingCall()`. In AUTO_ANSWER_SILENT the audio bridge and greeting/speech are removed from the inbound path; the recorder starts only if recording is on.

**Tech Stack:** Kotlin (plain, no Android imports for the state machine), JUnit 4, Android Studio/Gradle, Jetpack Compose (screen only)

**Spec:** `docs/SYSTEM-DESIGN.md` ("Call modes" section) and the Phase 0 pasted spec.

## Global Constraints

- minSdk 26, targetSdk 36, Kotlin 2.2+, Compose BOM 2025.10.01
- Call modes: NOTIFY_ONLY (default), AUTO_ANSWER_SILENT. ASSIST_SPEAK out of scope.
- After upgrade, auto-answer is off until the user turns it on (default = NOTIFY_ONLY).
- State machine: RINGING, ANSWER_REQUESTED, CONNECTED, ENDED, ANSWER_FAILED, MANUAL_ANSWER, ENDED_UNANSWERED.
- CONNECTED only when telephony callback reports OFFHOOK for this call within 4 seconds of accept request.
- In AUTO_ANSWER_SILENT: no audio bridge; recorder starts only if recording enabled in settings.
- NOTIFY_ONLY never calls acceptRingingCall(); posts notification with number and time.
- Duration runs from CONNECTED to ENDED; report label comes from final state, never from ringing time.
- Log every transition with tag `AuraCall`, call ID, and timestamp.
- State machine and timeout rules in plain Kotlin with no Android imports.
- Outbound booking calls out of scope — do not change their behavior.
- PowerShell 5.1 only for the apply script (no ternary, no ??, no ForEach-Object -Parallel).
- Build: `.\gradlew.bat :app:compileDebugKotlin`. Test: `.\gradlew.bat :app:testDebugUnitTest`. Both must pass.

## Review Focus

| Input / Condition | Expected Behavior |
|---|---|
| Normal connect (AUTO_ANSWER_SILENT, OFFHOOK within 4s) | RINGING → ANSWER_REQUESTED → CONNECTED → ENDED; duration from CONNECTED to ENDED; callType INCOMING_AUTO_ANSWERED |
| No OFFHOOK within 4 seconds | RINGING → ANSWER_REQUESTED → ANSWER_FAILED; callType INCOMING_ANSWER_FAILED; no bridge started |
| SecurityException on acceptRingingCall | ANSWER_REQUESTED → ANSWER_FAILED; wake word restored; no crash |
| Caller hangs up while ringing | RINGING → ENDED_UNANSWERED; callType INCOMING_UNANSWERED; no answer attempted |
| Manual answer (user picks up) | RINGING → MANUAL_ANSWER; AURA steps aside; no bridge, no report |
| NOTIFY_ONLY (default) | Never calls acceptRingingCall; posts notification with number and time; no answer |
| Report label | Comes from final state, never set at ringing time (fixes the reported bug) |

---

### Task 1: Create plain-Kotlin state machine `CallReceiveStateMachine.kt`

**Files:**
- Create: `android/app/src/main/java/in/diganta/aurabutler/callassistant/CallReceiveStateMachine.kt`

**Interfaces:**
- Consumes: nothing (pure Kotlin, no Android imports)
- Produces: `CallReceiveState` enum, `CallReceiveTransition` data class, `CallReceiveStateMachine` class with methods `onRing()`, `onAcceptRequested()`, `onOffhook()`, `onCallEnded()`, `onManualAnswer()`, `onConnectTimeout()`, `onAcceptSecurityException()`, `connectTimeoutElapsed()`, `timeInStateMs()`

- [ ] **Step 1.1: Write the failing test** `CallReceiveStateMachineTest.kt` — all six scenarios from Review Focus
- [ ] **Step 1.2: Run test to verify it fails** (`.\gradlew.bat :app:testDebugUnitTest --tests "*CallReceiveStateMachineTest*"`)
- [ ] **Step 1.3: Implement `CallReceiveStateMachine`** in `CallReceiveStateMachine.kt`
- [ ] **Step 1.4: Run test to verify it passes**
- [ ] **Step 1.5: Commit**

### Task 2: Add `callMode` to `CallAssistantSettings`

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/model/CallAssistantSettings.kt:9-16`

**Interfaces:**
- Consumes: nothing new
- Produces: `callMode: String = "NOTIFY_ONLY"` field on `CallAssistantSettings`

- [ ] **Step 2.1: Add `callMode` field** with default `"NOTIFY_ONLY"`
- [ ] **Step 2.2: Verify settings compile** (`.\gradlew.bat :app:compileDebugKotlin`)
- [ ] **Step 2.3: Commit**

### Task 3: Integrate state machine into `CallAssistantEngine`

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantEngine.kt`
- Modify: `android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantConfig.kt` (add `CONNECT_TIMEOUT_MS`)

**Interfaces:**
- Consumes: `CallReceiveStateMachine`, `CallAssistantSettings.callMode`
- Produces: state-driven call handling, silent active call (recorder only, no bridge), report callType from final state

- [ ] **Step 3.1: Add `CONNECT_TIMEOUT_MS = 4000` to `CallAssistantConfig`**
- [ ] **Step 3.2: Rewrite `onCallRinging`** — set RINGING state, log transition, branch on callMode (NOTIFY_ONLY: no timer, just notification; AUTO_ANSWER_SILENT: start ring-delay timer)
- [ ] **Step 3.3: Rewrite `onAutoAnswerTimeout`** — transition to ANSWER_REQUESTED, call `acceptRingingCall()`, start 4s connect watchdog
- [ ] **Step 3.4: Rewrite `onCallActive`** — OFFHOOK handling: CONNECTED if in ANSWER_REQUESTED within 4s, manual answer → MANUAL_ANSWER/step aside, outbound untouched
- [ ] **Step 3.5: Add `startActiveCallSilent()`** — recorder only if recording enabled, no audio bridge, no greeting/speech, no turn loop
- [ ] **Step 3.6: Rewrite `onCallEndedByTelecom` / `endCurrentCall`** — duration from CONNECTED to ENDED, callType from final state
- [ ] **Step 3.7: Handle SecurityException on accept** → ANSWER_FAILED, restore wake word
- [ ] **Step 3.8: Log every transition** with tag `AuraCall`, call ID, timestamp
- [ ] **Step 3.9: Run compile + existing call tests** — ensure no regressions
- [ ] **Step 3.10: Commit**

### Task 4: Wire up NOTIFY_ONLY notification in `CallAssistantService`

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantService.kt`

**Interfaces:**
- Consumes: `callAssistantSettings.callMode`
- Produces: notification posted for NOTIFY_ONLY rings (number + time), no answer attempted

- [ ] **Step 4.1: Ensure notification posts on ring for NOTIFY_ONLY** (leverages existing `AuraCallNotifications` path)
- [ ] **Step 4.2: Verify compile**
- [ ] **Step 4.3: Commit**

### Task 5: Hide spoken-greeting setting on `CallAssistantScreen`

**Files:**
- Modify: `android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantScreen.kt`

**Interfaces:**
- Consumes: `callAssistantSettings.callMode`
- Produces: greeting/opening-greeting setting hidden (ASSIST_SPEAK out of scope)

- [ ] **Step 5.1: Hide the Opening greeting card** from the screen
- [ ] **Step 5.2: Verify compose compiles**
- [ ] **Step 5.3: Commit**

### Task 6: Create PowerShell apply script

**Files:**
- Create: `Apply-AURA-Phase0-CallReceive.ps1` (project root)

**Interfaces:**
- Consumes: none
- Produces: backs up every changed file to timestamped folder, prints changes, idempotent, PowerShell 5.1 only

- [ ] **Step 6.1: Write the script** following existing handover pattern (backup, print, idempotent)
- [ ] **Step 6.2: Verify PowerShell 5.1 syntax** (no ternary, no ??, no ForEach-Object -Parallel)
- [ ] **Step 6.3: Commit**

### Task 7: Run compile and full unit test suite

**Files:**
- Test: existing + new `CallReceiveStateMachineTest.kt`

**Interfaces:**
- Consumes: all modified files
- Produces: clean compile, all tests pass

- [ ] **Step 7.1: Run `.\gradlew.bat :app:compileDebugKotlin`**
- [ ] **Step 7.2: Run `.\gradlew.bat :app:testDebugUnitTest`**
- [ ] **Step 7.3: Report results and stop at gate**

---

## Execution Order

All tasks are sequential (each depends on the previous). Estimated effort: ~6-8 hours.

**Plan complete and saved to `docs/superpowers/plans/2026-12-23-phase0-call-receive.md`.** The spec is fully detailed and unambiguous; proceeding with native implementation task-by-task.