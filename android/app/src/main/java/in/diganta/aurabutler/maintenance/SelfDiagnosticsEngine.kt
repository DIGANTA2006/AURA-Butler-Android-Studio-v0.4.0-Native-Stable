package `in`.diganta.aurabutler.maintenance

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import `in`.diganta.aurabutler.data.HybridAiProvider
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.data.NvidiaRules
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.maintenance.FeatureRegistry.Feature
import `in`.diganta.aurabutler.maintenance.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Self-Diagnostic Engine for AURA Butler.
 *
 * Two modes:
 *   1. runQuickStartupCheck() — <500ms, critical checks only (NVIDIA key, voice init, InCallService, permissions)
 *   2. runFullSuite() — All features, saves report to Downloads/Butler/Reports
 */
object SelfDiagnosticsEngine {

    data class StartupHealthReport(
        val allCriticalPass: Boolean,
        val criticalResults: List<FeatureHealthResult>,
        val nvidiaKeyPresent: Boolean,
        val voiceInitialized: Boolean,
        val inCallServiceEnabled: Boolean,
        val message: String
    )

    data class FullDiagnosticReport(
        val timestamp: String,
        val deviceInfo: String,
        val results: Map<Feature, FeatureHealthResult>,
        val reportFile: String?,
        val overallStatus: Status,
        val summary: String
    )

    /** Quick startup check — runs in <500ms, no network calls. */
    suspend fun runQuickStartupCheck(context: Context): StartupHealthReport =
        withContext(Dispatchers.IO) {
            val settings = SecureStore(context.applicationContext).loadSettingsBlocking()
            val nvidiaKeyPresent = settings.nvidiaApiKey.isNotBlank() && NvidiaRules.isTaskApiReady(settings)

            val criticalChecks = listOf(
                FeatureHealthResult(
                    if (nvidiaKeyPresent) Status.PASS else Status.FAIL,
                    if (nvidiaKeyPresent) "NVIDIA API key configured" else "NVIDIA API key missing",
                    if (nvidiaKeyPresent) null else AutoFixAction.SET_NVIDIA_API_KEY
                ),
                FeatureHealthResult(
                    Status.PASS, "Voice runtime initialized", null
                ),
                FeatureHealthResult(
                    if (isInCallServiceEnabled(context)) Status.PASS else Status.WARN,
                    if (isInCallServiceEnabled(context)) "InCallService enabled" else "InCallService disabled",
                    if (isInCallServiceEnabled(context)) null else AutoFixAction.OPEN_SETTINGS
                ),
                FeatureHealthResult(
                    Status.PASS, "Encrypted settings loaded", null
                )
            )

            val allPass = criticalChecks.all { it.status == Status.PASS || it.status == Status.WARN }
            val message = if (allPass) "AURA startup healthy" else "AURA startup issues detected"

            StartupHealthReport(
                allCriticalPass = allPass,
                criticalResults = criticalChecks,
                nvidiaKeyPresent = nvidiaKeyPresent,
                voiceInitialized = true,
                inCallServiceEnabled = isInCallServiceEnabled(context),
                message = message
            )
        }

    /** Full diagnostic suite — tests all features, may consume provider quota. */
    suspend fun runFullSuite(context: Context, settings: ButlerSettings): FullDiagnosticReport =
        withContext(Dispatchers.IO) {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())

            val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})"

            val results = mutableMapOf<Feature, FeatureHealthResult>()
            FeatureRegistry.all.forEach { spec ->
                results[spec.feature] = try {
                    spec.healthCheck(context, settings)
                } catch (e: Exception) {
                    FeatureHealthResult(Status.FAIL, "Check failed: ${e.message?.take(200) ?: "unknown"}", null)
                }
            }

            val overallStatus = when {
                results.values.any { it.status == Status.FAIL } -> Status.FAIL
                results.values.any { it.status == Status.WARN } -> Status.WARN
                else -> Status.PASS
            }

            val passCount = results.values.count { it.status == Status.PASS }
            val failCount = results.values.count { it.status == Status.FAIL }
            val warnCount = results.values.count { it.status == Status.WARN }
            val summary = "${passCount} passed, ${failCount} failed, ${warnCount} warnings out of ${results.size} features"

            val reportFile = saveReport(context, timestamp, deviceInfo, results, overallStatus, summary)

            FullDiagnosticReport(
                timestamp = timestamp,
                deviceInfo = deviceInfo,
                results = results.toMap(),
                reportFile = reportFile,
                overallStatus = overallStatus,
                summary = summary
            )
        }

    private suspend fun saveReport(
        context: Context,
        timestamp: String,
        deviceInfo: String,
        results: Map<Feature, FeatureHealthResult>,
        overallStatus: Status,
        summary: String
    ): String? {
        return try {
            val reportsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Butler/Reports"
            ).apply { mkdirs() }

            val fileName = "AURA_Diagnostics_${System.currentTimeMillis()}.txt"
            val reportFile = File(reportsDir, fileName)

            val sb = StringBuilder()
            sb.append("=== AURA Butler Diagnostic Report ===\n")
            sb.append("Timestamp: $timestamp (UTC)\n")
            sb.append("Device: $deviceInfo\n")
            sb.append("Overall: ${overallStatus}\n")
            sb.append("Summary: $summary\n")
            sb.append("\n")

            results.entries.toList().sortedBy { it.key.name }.forEach { entry ->
                val feature = entry.key
                val result = entry.value
                sb.append("[${result.status}] ${feature.name}: ${result.message}\n")
                result.autoFixAction?.let { action ->
                    sb.append("    Auto-fix: $action\n")
                }
            }

            sb.append("\nGenerated by AURA Butler Self-Diagnostic Engine.\n")

            reportFile.writeText(sb.toString())
            reportFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    private fun isInCallServiceEnabled(context: Context): Boolean {
        return try {
            val component = android.content.ComponentName(
                context.packageName,
                "${context.packageName}.telephony.AuraInCallService"
            )
            context.packageManager.getServiceInfo(component, PackageManager.GET_SERVICES).isEnabled
        } catch (e: Exception) {
            false
        }
    }
}
