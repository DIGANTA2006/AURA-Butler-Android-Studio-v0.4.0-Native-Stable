package `in`.diganta.aurabutler.image

import `in`.diganta.aurabutler.data.MediaReasonerProvider
import `in`.diganta.aurabutler.data.MediaReasonerRouting
import `in`.diganta.aurabutler.data.NemotronPageElementsClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase6And7RoutingTest {

    @Test
    fun imageStudioModesAndEditProvidersExist() {
        assertEquals(listOf(ImageStudioMode.GENERATE, ImageStudioMode.EDIT), ImageStudioMode.entries)
        assertEquals(
            listOf(
                ImageEditProvider.GEMINI,
                ImageEditProvider.QWEN,
                ImageEditProvider.OPENAI,
                ImageEditProvider.MODAL_GPU
            ),
            ImageEditProvider.entries
        )
        assertTrue(ImageSettings.DEFAULT_QWEN_EDIT_ENDPOINT.startsWith("https://"))
    }

    @Test
    fun nemotronPageElementsParsesTablesChartsAndFiltersLowConfidence() {
        val sampleJson = """
            {
              "data": [
                {
                  "index": 0,
                  "bounding_boxes": {
                    "title": [
                      { "x_min": 0.1, "y_min": 0.05, "x_max": 0.9, "y_max": 0.12, "confidence": 0.96 }
                    ],
                    "table": [
                      { "x_min": 0.1, "y_min": 0.30, "x_max": 0.9, "y_max": 0.70, "confidence": 0.91 }
                    ],
                    "chart": [
                      { "x_min": 0.1, "y_min": 0.75, "x_max": 0.5, "y_max": 0.95, "confidence": 0.12 }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = NemotronPageElementsClient.parseDetections(sampleJson)
        assertEquals(2, result.elements.size)
        assertEquals("title", result.elements[0].category)
        assertEquals("table", result.elements[1].category)
        assertEquals(1, result.countsByCategory["title"])
        assertEquals(1, result.countsByCategory["table"])
        assertNull(result.countsByCategory["chart"])
        assertTrue(result.summary.contains("1 title"))
        assertTrue(result.summary.contains("1 table"))
    }

    @Test
    fun nemotronPageElementsHandlesEmptyPayloadGracefully() {
        val result = NemotronPageElementsClient.parseDetections("{}")
        assertTrue(result.elements.isEmpty())
        assertTrue(result.summary.contains("No tables"))
    }

    @Test
    fun mediaReasonerRoutingPrefersCosmosThenGeminiInAuto() {
        val autoBoth = MediaReasonerRouting.candidates(
            choice = MediaReasonerProvider.AUTO,
            nvidiaReady = true,
            geminiReady = true
        )
        assertEquals(listOf(MediaReasonerProvider.NVIDIA_COSMOS, MediaReasonerProvider.GEMINI), autoBoth)

        val explicitGemini = MediaReasonerRouting.candidates(
            choice = MediaReasonerProvider.GEMINI,
            nvidiaReady = true,
            geminiReady = true
        )
        assertEquals(listOf(MediaReasonerProvider.GEMINI), explicitGemini)

        assertNull(MediaReasonerRouting.validateMedia(ByteArray(1024), "video/mp4"))
        assertNotNull(MediaReasonerRouting.validateMedia(ByteArray(0), "video/mp4"))
        assertNotNull(MediaReasonerRouting.validateMedia(ByteArray(16), "application/pdf"))
    }
}