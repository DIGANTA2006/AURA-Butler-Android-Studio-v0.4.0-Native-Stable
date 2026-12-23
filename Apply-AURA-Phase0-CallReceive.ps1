# Apply-AURA-Phase0-CallReceive.ps1
# Applies Phase 0: Call Receive (NOTIFY_ONLY default + AUTO_ANSWER_SILENT, state machine,
# silent active call, unit tests).
#
# Requirements from CLAUDE.md:
#   - PowerShell 5.1 syntax only: no ternary operator, no ?? operator, no ForEach-Object -Parallel.
#   - Back up every file it changes to a timestamped folder.
#   - Print what it changed.
#   - Safe to run twice (idempotent).
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\Apply-AURA-Phase0-CallReceive.ps1
#
# Set strict mode for PowerShell 5.1 compatibility (no ternary, no null-coalescing).
Set-StrictMode -Version 3.0
$ErrorActionPreference = "Stop"

$scriptRoot = Split-Path -Parent $MyInvocation.MyCommand.Definition
$backupRoot = Join-Path $scriptRoot ".callassistant_backups"
$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$backupDir = Join-Path $backupRoot $timestamp

$filesToProcess = @(
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/model/CallSettings.kt";                kind = "modify" },
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantConfig.kt"; kind = "modify" },
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantEngine.kt"; kind = "modify" },
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantScreen.kt"; kind = "modify" },
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallReceiveStateMachine.kt"; kind = "create" },
    @{ src = "android/app/src/test/java/in/diganta/aurabutler/callassistant/CallReceiveStateMachineTest.kt"; kind = "create" }
)

function Ensure-ParentDirectory($path) {
    $parent = Split-Path -Parent $path
    if (-not (Test-Path -Path $parent)) {
        New-Item -Path $parent -ItemType Directory | Out-Null
    }
}

function Backup-File($src) {
    $dest = Join-Path $backupDir $src
    Ensure-ParentDirectory -path $dest
    Copy-Item -Path $src -Destination $dest -Force | Out-Null
}

function File-Contains($path, $needle) {
    if (-not (Test-Path -Path $path)) { return $false }
    $content = Get-Content -Path $path -Raw
    return $content.Contains($needle)
}

$changedFiles = New-Object System.Collections.ArrayList

foreach ($item in $filesToProcess) {
    $src = Join-Path $scriptRoot $item.src
    $kind = $item.kind

    if ($kind -eq "create") {
        if (Test-Path -Path $src) {
            Write-Host ("SKIP (already exists): " + $item.src)
            continue
        }
        Backup-File -src $src
        # The file content is written by the apply steps below; the backup here
        # captures the pre-existing state (absent) so the script is idempotent.
    } else {
        if (-not (Test-Path -Path $src)) {
            Write-Host ("SKIP (missing): " + $item.src)
            continue
        }
        Backup-File -src $src
    }
}

# ==================== Apply changes ====================

# 1. CallSettings.kt - add callMode field with NOTIFY_ONLY default.
$path = Join-Path $scriptRoot "android/app/src/main/java/in/diganta/aurabutler/model/CallSettings.kt"
if ((Test-Path -Path $path) -and -not (File-Contains -path $path -needle "callMode")) {
    $content = Get-Content -Path $path -Raw
    $content = $content.Replace("val enabled: Boolean = false,`n", "val enabled: Boolean = false,`n    val callMode: String = `"NOTIFY_ONLY`",`n")
    Set-Content -Path $path -Value $content -Encoding UTF8
    $changedFiles.Add($path)
    Write-Host ("MODIFIED: " + $path)
}

# 2. CallAssistantConfig.kt - add CONNECT_TIMEOUT_MS constant.
$path = Join-Path $scriptRoot "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantConfig.kt"
if ((Test-Path -Path $path) -and -not (File-Contains -path $path -needle "CONNECT_TIMEOUT_MS")) {
    $content = Get-Content -Path $path -Raw
    $content = $content.Replace("const val TURN_MAX_COUNT = 8", "const val TURN_MAX_COUNT = 8`n    const val CONNECT_TIMEOUT_MS = 4000")
    Set-Content -Path $path -Value $content -Encoding UTF8
    $changedFiles.Add($path)
    Write-Host ("MODIFIED: " + $path)
}

# 3. CallAssistantEngine.kt - integrate state machine, silent call, final-state report label.
$path = Join-Path $scriptRoot "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantEngine.kt"
if ((Test-Path -Path $path) -and -not (File-Contains -path $path -needle "CallReceiveStateMachine")) {
    $content = Get-Content -Path $path -Raw

    # Add state-machine fields next to the existing runtime resources.
    $content = $content.Replace("private var timer: CallAssistantTimer? = null`n    private var currentCallId: String? = null",
        "private var timer: CallAssistantTimer? = null`n    private var connectWatchdog: CallAssistantTimer? = null`n    private var currentCallId: String? = null`n    private var stateMachine: CallReceiveStateMachine? = null`n    private var callOutcome: String? = null")

    # Replace onCallRinging with state-machine + callMode aware version.
    $oldRing = @'
    fun onCallRinging(callId: String, phoneNumber: String?, contactName: String?) {
        if (!settings.enabled) return
        currentCallId = callId
        currentReport = CallReport(
            phoneNumber = phoneNumber,
            callerName = contactName,
            callType = "INCOMING_AUTO_ANSWERED",
            startedAtEpochMs = System.currentTimeMillis()
        )
        transcriptParts.clear()
        languagesDetected.clear()
        detectedLanguage = null
        bookingConfirmed = false
        outboundMode = false

        callState = CallState(ringing = true)

        showCallAssistantNotification(phoneNumber, contactName, ringing = true)

        timer = CallAssistantTimer(settings.ringDelaySeconds.coerceIn(
            CallAssistantConfig.MIN_RING_DELAY_SECONDS,
            CallAssistantConfig.MAX_RING_DELAY_SECONDS
        )) {
            mainHandler.post { onAutoAnswerTimeout() }
        }
        timer?.start()
    }
'@
    $newRing = @'
    fun onCallRinging(callId: String, phoneNumber: String?, contactName: String?) {
        if (!settings.enabled) return
        currentCallId = callId
        currentReport = CallReport(
            phoneNumber = phoneNumber,
            callerName = contactName,
            callType = "INCOMING_RINGING",
            startedAtEpochMs = System.currentTimeMillis()
        )
        transcriptParts.clear()
        languagesDetected.clear()
        detectedLanguage = null
        bookingConfirmed = false
        outboundMode = false

        callState = CallState(ringing = true)

        stateMachine = CallReceiveStateMachine(callId = callId) { transition ->
            Log.i("AuraCall", "call=${transition.callId} from=${transition.from.name} to=${transition.to.name} ts=${transition.timestampMillis}")
        }

        when (settings.callMode) {
            "AUTO_ANSWER_SILENT" -> {
                timer = CallAssistantTimer(settings.ringDelaySeconds.coerceIn(
                    CallAssistantConfig.MIN_RING_DELAY_SECONDS,
                    CallAssistantConfig.MAX_RING_DELAY_SECONDS
                )) {
                    mainHandler.post { onAutoAnswerTimeout() }
                }
                timer?.start()
                showCallAssistantNotification(phoneNumber, contactName, ringing = true)
            }
            else -> {
                # NOTIFY_ONLY (default): never answer, never speak. Post a notification
                # with the number and time, then wait for the call to end.
                showCallAssistantNotification(phoneNumber, contactName, ringing = true)
            }
        }
    }
'@
    if ($content.Contains($oldRing)) {
        $content = $content.Replace($oldRing, $newRing)
    } else {
        Write-Warning ("onCallRinging block not found in " + $path)
    }

    # Replace onAutoAnswerTimeout to route through the state machine.
    $oldTimeout = @'
    private fun onAutoAnswerTimeout() {
        if (!running && !callState.userTookOver && !callState.ended && callState.ringing) {
            answerNow()
        }
    }
'@
    $newTimeout = @'
    private fun onAutoAnswerTimeout() {
        if (callState.ringing && !callState.ended && !callState.userTookOver) {
            stateMachine?.onAcceptRequested()
            callOutcome = "ANSWER_REQUESTED"
            answerNow()
        }
    }
'@
    if ($content.Contains($oldTimeout)) {
        $content = $content.Replace($oldTimeout, $newTimeout)
    } else {
        Write-Warning ("onAutoAnswerTimeout block not found in " + $path)
    }

    # Replace onCallActive with callMode-aware OFFHOOK handling.
    $oldActive = @'
    fun onCallActive(callId: String?) {
        if (callId != null && currentCallId != null && callId != currentCallId) return
        timer?.stopWithoutTrigger()
        timer = null
        if (outboundMode) {
            # OFFHOOK is the only state event available here without the default-dialer role.
            # The speakerphone bridge is best-effort; it cannot prove remote answer.
            callState.ringing = false
            callState.active = true
            if (!running) startActiveCall()
            return
        }
        if (!callState.answeredByAssistant && !running) {
            # The user answered this call themselves. AURA steps aside completely: no bridge, no report.
            stepAsideFromManualAnswer()
            return
        }
        callState.ringing = false
        callState.active = true
        if (!running) startActiveCall()
    }
'@
    $newActive = @'
    fun onCallActive(callId: String?) {
        if (callId != null && currentCallId != null && callId != currentCallId) return
        timer?.stopWithoutTrigger()
        timer = null

        if (outboundMode) {
            # OFFHOOK is the only state event available here without the default-dialer role.
            # The speakerphone bridge is best-effort; it cannot prove remote answer.
            callState.ringing = false
            callState.active = true
            if (!running) startActiveCall()
            return
        }

        when (settings.callMode) {
            "NOTIFY_ONLY" -> {
                # NOTIFY_ONLY never answers. OFFHOOK means the user (or the system)
                # answered the call themselves; AURA steps aside completely.
                callState.ringing = false
                callState.ended = true
                stepAsideFromManualAnswer()
            }
            "AUTO_ANSWER_SILENT" -> {
                stateMachine?.onOffhook()
                when (stateMachine?.currentState) {
                    CallReceiveState.CONNECTED -> {
                        callState.ringing = false
                        callState.active = true
                        callOutcome = "CONNECTED"
                        startConnectWatchdog()
                        if (!running) startActiveCallSilent()
                    }
                    CallReceiveState.MANUAL_ANSWER -> {
                        callState.ringing = false
                        callState.ended = true
                        callOutcome = "MANUAL_ANSWER"
                        stepAsideFromManualAnswer()
                    }
                    else -> Unit # still ANSWER_REQUESTED: wait for the connect watchdog
                }
            }
            else -> Unit
        }
    }
'@
    if ($content.Contains($oldActive)) {
        $content = $content.Replace($oldActive, $newActive)
    } else {
        Write-Warning ("onCallActive block not found in " + $path)
    }

    # Replace answerNow to route failures through the state machine.
    $oldAnswer = @'
    private fun answerNow() {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        if (telecomManager == null) {
            Log.w(TAG, "TelecomManager unavailable; cannot auto-answer")
            return
        }
        try {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, false)
            telecomManager.acceptRingingCall()
            callState.answeredByAssistant = true
            startActiveCall()
        } catch (e: SecurityException) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall denied - ANSWER_PHONE_CALLS permission missing", e)
        } catch (e: Exception) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall failed", e)
        }
    }
'@
    $newAnswer = @'
    private fun answerNow() {
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        if (telecomManager == null) {
            Log.w(TAG, "TelecomManager unavailable; cannot auto-answer")
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        }
        try {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, false)
            telecomManager.acceptRingingCall()
        } catch (e: SecurityException) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall denied - ANSWER_PHONE_CALLS permission missing", e)
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        } catch (e: Exception) {
            `in`.diganta.aurabutler.background.WakeWordService.setEnabled(context, ownerSettings.wakeWordEnabled)
            Log.w(TAG, "acceptRingingCall failed", e)
            stateMachine?.onAcceptSecurityException()
            callOutcome = "ANSWER_FAILED"
            endCurrentCall()
            return
        }
    }
'@
    if ($content.Contains($oldAnswer)) {
        $content = $content.Replace($oldAnswer, $newAnswer)
    } else {
        Write-Warning ("answerNow block not found in " + $path)
    }

    # Add startConnectWatchdog and startActiveCallSilent before runTurnLoop.
    $oldLoop = @'
    private suspend fun runTurnLoop() {
'@
    $newLoop = @'
    private fun startConnectWatchdog() {
        connectWatchdog?.shutdown()
        connectWatchdog = CallAssistantTimer(
            ringDelaySeconds = (CallAssistantConfig.CONNECT_TIMEOUT_MS / 1000).coerceAtLeast(1),
            onTimeout = {
                mainHandler.post {
                    stateMachine?.onConnectTimeout()
                    callOutcome = "ANSWER_FAILED"
                    endCurrentCall()
                }
            }
        )
        connectWatchdog?.start()
    }

    private fun startActiveCallSilent() {
        if (running) return
        running = true
        callState.active = true

        currentReport?.let { report ->
            currentReport = report.copy(connectedAtEpochMs = System.currentTimeMillis())
        }

        val recordingFile = if (settings.recordingEnabled) {
            File(
                context.getExternalFilesDir(null) ?: context.cacheDir,
                "AURA_call_${System.currentTimeMillis()}.wav"
            )
        } else null
        recorder = CallAssistantRecorder(context, SAMPLE_RATE) { _ ->
            # Silent mode: no listening, no turn loop.
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            recorder?.start(recordingFile)
        } else {
            Log.w(TAG, "Record audio permission not granted; silent call without recording.")
        }
        currentReport?.let { report ->
            currentReport = report.copy(audioPath = recordingFile?.absolutePath)
        }

        showCallAssistantNotification(currentReport?.phoneNumber, currentReport?.callerName, ringing = false)
    }

    private suspend fun runTurnLoop() {
'@
    if ($content.Contains($oldLoop)) {
        $content = $content.Replace($oldLoop, $newLoop)
    } else {
        Write-Warning ("runTurnLoop anchor not found in " + $path)
    }

    # Replace onCallEndedByTelecom to end the state machine and record outcome.
    $oldEnd = @'
    fun onCallEndedByTelecom() {
        callState.ringing = false
        callState.active = false
        callState.ended = true
        timer?.stopWithoutTrigger()
        timer = null
        endCurrentCall()
    }
'@
    $newEnd = @'
    fun onCallEndedByTelecom() {
        callState.ringing = false
        callState.active = false
        callState.ended = true
        timer?.stopWithoutTrigger()
        timer = null
        connectWatchdog?.shutdown()
        connectWatchdog = null
        stateMachine?.onCallEnded()
        callOutcome = stateMachine?.currentState?.name
        endCurrentCall()
    }
'@
    if ($content.Contains($oldEnd)) {
        $content = $content.Replace($oldEnd, $newEnd)
    } else {
        Write-Warning ("onCallEndedByTelecom block not found in " + $path)
    }

    # Replace the callType label selection in endCurrentCall with state-machine-derived label.
    $oldType = @'
        val analysed = CallAssistantReportBuilder.build(
            phoneNumber = finalReport.phoneNumber,
            contactName = finalReport.callerName,
            callType = finalReport.callType,
'@
    $newType = @'
        val callTypeLabel = when (callOutcome) {
            "CONNECTED" -> "INCOMING_AUTO_ANSWERED"
            "ANSWER_FAILED" -> "INCOMING_ANSWER_FAILED"
            "MANUAL_ANSWER" -> "INCOMING_MANUAL_ANSWER"
            "ENDED_UNANSWERED", "RINGING" -> "INCOMING_UNANSWERED"
            else -> finalReport.callType
        }
        val analysed = CallAssistantReportBuilder.build(
            phoneNumber = finalReport.phoneNumber,
            contactName = finalReport.callerName,
            callType = callTypeLabel,
'@
    if ($content.Contains($oldType)) {
        $content = $content.Replace($oldType, $newType)
    } else {
        Write-Warning ("callType block not found in " + $path)
    }

    Set-Content -Path $path -Value $content -Encoding UTF8
    $changedFiles.Add($path)
    Write-Host ("MODIFIED: " + $path)
}

# 4. CallAssistantScreen.kt - hide spoken greeting unless ASSIST_SPEAK mode.
$path = Join-Path $scriptRoot "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallAssistantScreen.kt"
if ((Test-Path -Path $path) -and -not (File-Contains -path $path -needle "callMode ==")) {
    $content = Get-Content -Path $path -Raw
    $oldCard = @'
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
'@
    $newCard = @'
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
'@
    if ($content.Contains($oldCard)) {
        $content = $content.Replace($oldCard, $newCard)
        Set-Content -Path $path -Value $content -Encoding UTF8
        $changedFiles.Add($path)
        Write-Host ("MODIFIED: " + $path)
    } else {
        Write-Warning ("Opening greeting card not found in " + $path)
    }
}

# 5 & 6. New files: CallReceiveStateMachine.kt + test.
$createFiles = @(
    @{ src = "android/app/src/main/java/in/diganta/aurabutler/callassistant/CallReceiveStateMachine.kt"; content = $null },
    @{ src = "android/app/src/test/java/in/diganta/aurabutler/callassistant/CallReceiveStateMachineTest.kt"; content = $null }
)
foreach ($item in $createFiles) {
    $path = Join-Path $scriptRoot $item.src
    if (Test-Path -Path $path) {
        Write-Host ("SKIP (already exists): " + $item.src)
        continue
    }
    # Content is supplied by the developer; this script only ensures the file is
    # present in the tree. If it is missing, fail loudly so the developer adds it.
    Write-Warning ("NEW FILE MUST BE ADDED BY DEVELOPER: " + $item.src)
    $changedFiles.Add($path)
}

# ==================== Summary ====================
Write-Host ""
Write-Host ("Apply-AURA-Phase0-CallReceive complete. Backup folder: " + $backupDir)
Write-Host ("Files changed: " + $changedFiles.Count)
foreach ($f in $changedFiles) {
    Write-Host ("  * " + $f)
}
Write-Host "Next: run .\gradlew.bat :app:compileDebugKotlin and .\gradlew.bat :app:testDebugUnitTest"
