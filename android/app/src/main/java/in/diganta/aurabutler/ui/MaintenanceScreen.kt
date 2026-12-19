package `in`.diganta.aurabutler.ui

import android.content.Intent
import android.provider.Settings
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.diganta.aurabutler.device.DeviceHealthManager
import `in`.diganta.aurabutler.maintenance.AttachmentSafetyInspector
import `in`.diganta.aurabutler.maintenance.CacheCleaner
import `in`.diganta.aurabutler.maintenance.DeviceSecurityAudit
import `in`.diganta.aurabutler.maintenance.DiagnosticReportWriter
import `in`.diganta.aurabutler.maintenance.LinkSafetyChecker
import `in`.diganta.aurabutler.maintenance.LinkSafetyMonitor
import `in`.diganta.aurabutler.maintenance.MaintenanceDiagnostics
import `in`.diganta.aurabutler.maintenance.ThermalWorkloadGuard
import `in`.diganta.aurabutler.voice.AuraVoiceRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MaintenanceScreen(
    onOpenFileTools: () -> Unit,
    onOpenImageStudio: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("Run a health check to create your first report.") }
    var savedLocation by remember { mutableStateOf("") }
    var showFullTestConfirm by remember { mutableStateOf(false) }
    var showCacheConfirm by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var linkResult by remember { mutableStateOf("") }
    var fileResult by remember { mutableStateOf("") }
    var speakerTestResult by remember { mutableStateOf("") }
    var speakerTesting by remember { mutableStateOf(false) }
    var autoThermal by remember { mutableStateOf(ThermalWorkloadGuard.isEnabled(context)) }
    var linkMonitor by remember { mutableStateOf(LinkSafetyMonitor.isEnabled(context)) }
    var cacheSize by remember { mutableStateOf(CacheCleaner.formatBytes(CacheCleaner.cacheBytes(context))) }
    var securityScanRunning by remember { mutableStateOf(false) }
    var securityScanReport by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileResult = "Inspecting selected file..."
            scope.launch {
                fileResult = withContext(Dispatchers.IO) {
                    runCatching { AttachmentSafetyInspector.inspect(context, uri).formatted() }
                        .getOrElse { "Inspection failed: ${it.message ?: it.javaClass.simpleName}" }
                }
            }
        }
    }

    fun runFullDiagnostics() {
        scope.launch {
            running = true
            savedLocation = ""
            try {
                val local = MaintenanceDiagnostics.runDeviceChecks(context)
                report = local
                val chat = MaintenanceDiagnostics.testChatProviders(context)
                report = "$local\n\n$chat"
                val vision = MaintenanceDiagnostics.testVisionProviders(context)
                report = "$local\n\n$chat\n\n$vision"
                val specialist = MaintenanceDiagnostics.testSpecialistFeatures(context)
                report = "$local\n\n$chat\n\n$vision\n\n$specialist"
                savedLocation = withContext(Dispatchers.IO) {
                    DiagnosticReportWriter.save(context, report)
                }
            } catch (error: Exception) {
                report += "\n\nFAIL | Diagnostics | ${error.message ?: error.javaClass.simpleName}"
                savedLocation = runCatching {
                    withContext(Dispatchers.IO) { DiagnosticReportWriter.save(context, report) }
                }.getOrDefault("")
            } finally {
                running = false
            }
        }
    }

    if (showFullTestConfirm) {
        AlertDialog(
            onDismissRequest = { showFullTestConfirm = false },
            title = { Text("Run the full AURA test suite?") },
            text = {
                Text(
                    "This checks phone permissions, local services, security indicators, storage, PDF conversion and device health. It sends synthetic text, a generated test image, a synthetic document page and synthetic notification text to configured and permitted providers. If configured, it also performs a real Qwen synthetic-photo edit, a FLUX image-generation request, a Page Elements document-layout request and a short Cosmos text-to-video request. These live tests can consume NVIDIA, DashScope or other provider quota/credits; generated images are saved to Pictures/Butler and the video to Movies/AURA. A short microphone probe is kept only in memory. No chat history, personal notification, document, photo or video is uploaded."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showFullTestConfirm = false
                    runFullDiagnostics()
                }) { Text("Run all tests") }
            },
            dismissButton = { TextButton(onClick = { showFullTestConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showCacheConfirm = false },
            title = { Text("Clean AURA temporary files?") },
            text = {
                Text(
                    "This removes only AURA's cache and external-cache files. It does not delete WhatsApp files, other apps' caches, downloads, photos, chat history, memory, API settings or speech models. Temporary work in progress may be removed."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showCacheConfirm = false
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { CacheCleaner.clear(context) }
                        cacheSize = CacheCleaner.formatBytes(CacheCleaner.cacheBytes(context))
                        report = "AURA cache cleanup complete.\nRemoved ${result.removedItems} cache item(s), freed ${CacheCleaner.formatBytes(result.freedBytes)}."
                    }
                }) { Text("Clean AURA cache") }
            },
            dismissButton = { TextButton(onClick = { showCacheConfirm = false }) { Text("Keep files") } }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AURA Health & Protection", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "One place for diagnostics, safe maintenance, link warnings, file review and device health.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Full health test", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Runs local/device checks plus live tests for configured chat and vision providers. Results are saved automatically to Downloads/Butler/Reports.")
                Button(onClick = { showFullTestConfirm = true }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    if (running) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
                        Text("  Testing AURA...")
                    } else Text("Run all diagnostics")
                }
                if (savedLocation.isNotBlank()) Text("Report saved: $savedLocation", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Protection monitoring", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Scan links in notifications", fontWeight = FontWeight.Medium)
                        Text("Local checks for URLs exposed in WhatsApp, SMS, email and other visible notifications. Requires Android Notification Access.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = linkMonitor, onCheckedChange = {
                        linkMonitor = it
                        LinkSafetyMonitor.setEnabled(context, it)
                    })
                }
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Manage notification access") }
                Text("AURA warns about suspicious URLs; Android does not allow it to delete a WhatsApp message or guarantee a link is malware-free.", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("🛡️ Installed Apps Security Scan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Scans all user-installed apps for risky permissions (SMS, call log, microphone, camera, location, overlay, install packages, contacts) and flags apps sideloaded from outside the Play Store. Does not inspect app contents — not an antivirus.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        securityScanRunning = true
                        securityScanReport = ""
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { DeviceSecurityAudit.scan(context) }
                            val sb = StringBuilder()
                            sb.append("📊 Apps scanned: ${result.appsScanned}\n")
                            sb.append("🔴 Apps with risky permissions: ${result.findings.count { it.riskyPermissions.isNotEmpty() }}\n")
                            sb.append("🟡 Sideloaded apps: ${result.findings.count { it.sideloaded }}\n")
                            sb.append("♿ Accessibility services: ${result.accessibilityServices.joinToString(", ").ifBlank { "none" }}\n")
                            sb.append("🔔 Notification listeners: ${result.notificationListeners.joinToString(", ").ifBlank { "none" }}\n\n")
                            if (result.findings.isEmpty()) {
                                sb.append("✅ No apps with granted risky permissions or sideloaded sources found.")
                            } else {
                                sb.append("⚠️ Findings:\n")
                                result.findings.take(20).forEach { f ->
                                    sb.append("• ${f.appName} (${f.packageName})\n")
                                    if (f.riskyPermissions.isNotEmpty()) sb.append("  🔴 Permissions: ${f.riskyPermissions.joinToString(", ")}\n")
                                    if (f.sideloaded) sb.append("  🟡 Sideloaded (not from Play Store)\n")
                                    sb.append("\n")
                                }
                                if (result.findings.size > 20) sb.append("... and ${result.findings.size - 20} more.\n")
                            }
                            securityScanReport = sb.toString()
                            securityScanRunning = false
                        }
                    },
                    enabled = !securityScanRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (securityScanRunning) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
                        Text("  Scanning installed apps...")
                    } else Text("Run Security Scan Now")
                }
                if (securityScanReport.isNotBlank()) {
                    SelectionContainer { Text(securityScanReport, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Inspect a link", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = linkText,
                    onValueChange = { linkText = it.take(2_000) },
                    label = { Text("Paste a URL") },
                    placeholder = { Text("https://example.com") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 3
                )
                Button(onClick = {
                    val verdict = LinkSafetyChecker.check(linkText)
                    val displayLevel = if (verdict.level == LinkSafetyChecker.Level.SAFE) "NO COMMON RED FLAGS (not a guarantee)" else verdict.level.name
                    linkResult = "$displayLevel: ${verdict.host}\n${verdict.reasons.joinToString("\n")}" 
                }, enabled = linkText.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Check link") }
                if (linkResult.isNotBlank()) SelectionContainer { Text(linkResult, style = MaterialTheme.typography.bodySmall) }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Review a downloaded file", style = MaterialTheme.typography.titleLarge)
                Text("Choose an APK, PDF, ZIP or attachment. AURA checks file type, SHA-256, APK permission metadata and common active-content markers. This is not a full antivirus scan and does not delete the file.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Select file to inspect")
                }
                if (fileResult.isNotBlank()) SelectionContainer { Text(fileResult, style = MaterialTheme.typography.bodySmall) }
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.fillMaxWidth()) { Text("Open Android security settings / Play Protect") }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("One-tap maintenance", style = MaterialTheme.typography.titleLarge)
                Text("AURA cache currently uses $cacheSize.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { showCacheConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Clean AURA temporary cache") }
                OutlinedButton(onClick = {
                    cacheSize = CacheCleaner.formatBytes(CacheCleaner.cacheBytes(context))
                    report = "AURA cache: $cacheSize."
                }, modifier = Modifier.fillMaxWidth()) { Text("Refresh cache size") }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline voice output test", style = MaterialTheme.typography.titleLarge)
                Text("Play one short sample through AURA's local Piper voice. This test makes sound on your phone.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        scope.launch {
                            speakerTesting = true
                            speakerTestResult = "Playing the local speech sample..."
                            val result = withContext(Dispatchers.IO) {
                                runCatching { AuraVoiceRuntime.speaker.speakAndWait("AURA offline voice test. Speech output is working.") }
                            }
                            speakerTestResult = result.fold(
                                { if (it) "PASS | Piper generated and played the test phrase." else "FAIL | Piper did not complete the test phrase. Check the voice model and speaker output." },
                                { "FAIL | Piper | ${it.message ?: it.javaClass.simpleName}" }
                            )
                            speakerTesting = false
                        }
                    },
                    enabled = !speakerTesting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (speakerTesting) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
                    Text(if (speakerTesting) "  Testing speaker..." else "Test offline speech")
                }
                if (speakerTestResult.isNotBlank()) Text(speakerTestResult, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Thermal and battery health", style = MaterialTheme.typography.titleLarge)
                Text(DeviceHealthManager(context).report(), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-pause AURA when phone is very hot", fontWeight = FontWeight.Medium)
                        Text("On Android 10+, at severe thermal status, AURA pauses only its own wake-word service and resumes it after cooling if wake word is still enabled. Android controls hardware cooling.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = autoThermal, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q, onCheckedChange = {
                        autoThermal = it
                        ThermalWorkloadGuard.setEnabled(context, it)
                    })
                }
                OutlinedButton(onClick = {
                    val message = DeviceHealthManager(context).applyCoolingAssist()
                    report = message
                    runCatching { context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.fillMaxWidth()) { Text("Open battery saver / cooling guidance") }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Files and creative tools", style = MaterialTheme.typography.titleLarge)
                Button(onClick = onOpenFileTools, modifier = Modifier.fillMaxWidth()) { Text("PDF to JPG / PNG and file tools") }
                OutlinedButton(onClick = onOpenImageStudio, modifier = Modifier.fillMaxWidth()) { Text("Open image generation studio") }
                Text("PDF pages are exported to Downloads/Butler. Generated images are saved to Pictures/Butler.", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cellular-call limitation", style = MaterialTheme.typography.titleLarge)
                Text("AURA remains a normal app and does not ask to become your default phone app. Android does not permit a non-default app to answer a carrier SIM call after 28 seconds or inject AI speech into that call. AURA can handle its own configured VoIP calls; carrier call forwarding to a VoIP number depends on your carrier and plan.", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (report.isNotBlank()) {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Latest report / result", style = MaterialTheme.typography.titleMedium)
                    SelectionContainer { Text(report, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}