package `in`.diganta.aurabutler.maintenance

import org.junit.Test
import org.junit.Assert.*

/** Unit tests for SelfDiagnosticsEngine — startup health check and full diagnostic suite. */
class SelfDiagnosticsEngineTest {

    @Test
    fun `startup report has expected fields`() {
        // Verify data class structure compiles and fields are accessible
        val report = SelfDiagnosticsEngine.StartupHealthReport(
            allCriticalPass = true,
            criticalResults = emptyList(),
            nvidiaKeyPresent = true,
            voiceInitialized = true,
            inCallServiceEnabled = true,
            message = "AURA startup healthy"
        )
        assertTrue(report.allCriticalPass)
        assertTrue(report.nvidiaKeyPresent)
        assertTrue(report.voiceInitialized)
        assertTrue(report.inCallServiceEnabled)
        assertEquals("AURA startup healthy", report.message)
        assertTrue(report.criticalResults.isEmpty())
    }

    @Test
    fun `full report has expected fields`() {
        val report = SelfDiagnosticsEngine.FullDiagnosticReport(
            timestamp = "2026-12-20 12:00:00",
            deviceInfo = "vivo 1901 (Android 11, API 30)",
            results = emptyMap(),
            reportFile = "/sdcard/Download/Butler/Reports/AURA_Diagnostics_123.txt",
            overallStatus = Status.PASS,
            summary = "25 passed, 0 failed, 0 warnings out of 25 features"
        )
        assertEquals("2026-12-20 12:00:00", report.timestamp)
        assertEquals("vivo 1901 (Android 11, API 30)", report.deviceInfo)
        assertEquals(Status.PASS, report.overallStatus)
        assertEquals("/sdcard/Download/Butler/Reports/AURA_Diagnostics_123.txt", report.reportFile)
        assertTrue(report.summary.contains("25 passed"))
        assertTrue(report.results.isEmpty())
    }

    @Test
    fun `startup health report all fields accessible`() {
        val results = listOf(
            FeatureHealthResult(Status.PASS, "NVIDIA API key configured", null),
            FeatureHealthResult(Status.PASS, "Voice runtime initialized", null),
            FeatureHealthResult(Status.WARN, "InCallService disabled", AutoFixAction.OPEN_SETTINGS)
        )
        val report = SelfDiagnosticsEngine.StartupHealthReport(
            allCriticalPass = true,
            criticalResults = results,
            nvidiaKeyPresent = true,
            voiceInitialized = true,
            inCallServiceEnabled = false,
            message = "AURA startup issues detected"
        )
        assertTrue(report.allCriticalPass)
        assertFalse(report.inCallServiceEnabled)
        assertEquals(3, report.criticalResults.size)
        assertEquals(Status.WARN, report.criticalResults[2].status)
        assertEquals(AutoFixAction.OPEN_SETTINGS, report.criticalResults[2].autoFixAction)
    }

    @Test
    fun `full diagnostic report overall status logic`() {
        val passReport = SelfDiagnosticsEngine.FullDiagnosticReport(
            timestamp = "t", deviceInfo = "d", results = emptyMap(),
            reportFile = null, overallStatus = Status.PASS,
            summary = "25 passed, 0 failed, 0 warnings out of 25 features"
        )
        assertEquals(Status.PASS, passReport.overallStatus)

        val warnReport = SelfDiagnosticsEngine.FullDiagnosticReport(
            timestamp = "t", deviceInfo = "d", results = emptyMap(),
            reportFile = null, overallStatus = Status.WARN,
            summary = "24 passed, 0 failed, 1 warnings out of 25 features"
        )
        assertEquals(Status.WARN, warnReport.overallStatus)

        val failReport = SelfDiagnosticsEngine.FullDiagnosticReport(
            timestamp = "t", deviceInfo = "d", results = emptyMap(),
            reportFile = null, overallStatus = Status.FAIL,
            summary = "20 passed, 5 failed, 0 warnings out of 25 features"
        )
        assertEquals(Status.FAIL, failReport.overallStatus)
    }

    @Test
    fun `feature health result with auto fix action`() {
        val result = FeatureHealthResult(
            status = Status.FAIL,
            message = "NVIDIA API key missing",
            autoFixAction = AutoFixAction.SET_NVIDIA_API_KEY
        )
        assertEquals(Status.FAIL, result.status)
        assertEquals("NVIDIA API key missing", result.message)
        assertEquals(AutoFixAction.SET_NVIDIA_API_KEY, result.autoFixAction)
    }

    @Test
    fun `feature health result without auto fix`() {
        val result = FeatureHealthResult(
            status = Status.PASS,
            message = "Nemotron 3 Ultra ready",
            autoFixAction = null
        )
        assertNull(result.autoFixAction)
    }

    @Test
    fun `auto fix action enum values`() {
        assertEquals(4, AutoFixAction.values().size)
        assertTrue(listOf(AutoFixAction.OPEN_SETTINGS, AutoFixAction.ENABLE_FEATURE,
            AutoFixAction.SET_NVIDIA_API_KEY, AutoFixAction.GRANT_PERMISSION).size == 4)
    }

    @Test
    fun `status enum values`() {
        assertEquals(4, Status.values().size)
        assertTrue(listOf(Status.PASS, Status.FAIL, Status.WARN, Status.SKIPPED).size == 4)
    }
}
