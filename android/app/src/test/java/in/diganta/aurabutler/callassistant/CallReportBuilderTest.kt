package `in`.diganta.aurabutler.callassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallReportBuilderTest {

    @Test fun buildReportWithDurationAndLanguage() {
        val report = CallAssistantReportBuilder.build(
            phoneNumber = "+14155550000",
            contactName = "Alice",
            callType = "INCOMING_AUTO_ANSWERED",
            startedAtEpochMs = 1_000_000_000_000L,
            connectedAtEpochMs = 1_000_000_060_000L,
            endedAtEpochMs = 1_000_000_150_000L,
            detectedLanguage = "bn",
            languagesDetected = listOf("bn", "en"),
            transcript = "নমস্কার, আমি একটি অ্যাপয়েন্টমেন্ট চাই।",
            audioPath = "/storage/emulated/0/Android/data/.../AURA_call_123.wav",
            bookingConfirmed = true
        )

        assertEquals("Alice", report.callerName)
        assertEquals("+14155550000", report.phoneNumber)
        assertEquals("INCOMING_AUTO_ANSWERED", report.callType)
        assertEquals(90L, report.durationSeconds)
        assertEquals("bn", report.detectedLanguage)
        assertEquals(listOf("bn", "en"), report.languagesDetected)
        assertTrue(report.bookingConfirmed)
        assertNotNull(report.transcript)
        assertEquals("/storage/emulated/0/Android/data/.../AURA_call_123.wav", report.audioPath)
        assertEquals(90_000L, report.durationMs)
    }

    @Test fun callNeverConnectedHasZeroDuration() {
        val report = CallAssistantReportBuilder.build(
            phoneNumber = null,
            contactName = null,
            callType = "OUTBOUND_BOOKING",
            startedAtEpochMs = 1_000L,
            connectedAtEpochMs = 0L,
            endedAtEpochMs = 1_000L,
            detectedLanguage = "en",
            languagesDetected = emptyList(),
            transcript = null,
            audioPath = null,
            bookingConfirmed = false
        )
        assertEquals(0L, report.durationSeconds)
        assertEquals(0L, report.durationMs)
    }

    @Test fun purposeIsExtractedFromTranscript() {
        val report = CallAssistantReportBuilder.build(
            phoneNumber = null,
            contactName = null,
            callType = "INCOMING_AUTO_ANSWERED",
            startedAtEpochMs = 0L,
            connectedAtEpochMs = 0L,
            endedAtEpochMs = 0L,
            detectedLanguage = "en",
            languagesDetected = emptyList(),
            transcript = "I want to book an appointment for tomorrow.",
            audioPath = null,
            bookingConfirmed = false
        )
        assertEquals("Schedule an appointment or meeting", report.purpose)
    }
}
