package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.ui.ChatRouteBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase8AutoRouterAndCheckerTest {

    @Test
    fun chatRouteBadgeFormatsProvidersAndLatency() {
        assertEquals("NVIDIA \u00B7 Cosmos 3 \u00B7 1.5s", ChatRouteBadge.format("nvidia-cosmos-reasoner", 1500L))
        assertEquals("NVIDIA \u00B7 Page Elements \u00B7 2.4s", ChatRouteBadge.format("nvidia-page-elements", 2400L))
        assertEquals("Gemini \u00B7 Multimodal \u00B7 0.9s", ChatRouteBadge.format("gemini-media-reasoner", 900L))
        assertEquals("NVIDIA \u00B7 Nemotron", ChatRouteBadge.format("nvidia-nemotron", 0L))
        assertEquals("On-device", ChatRouteBadge.format("local-butler", 40L))
        assertEquals("", ChatRouteBadge.format("", 500L))
    }

    @Test
    fun documentLayoutAutoRouterMatchesStructuredPromptsOnly() {
        assertTrue(ChatMediaAutoRouter.shouldScanPageElements("Extract the table from this marksheet"))
        assertTrue(ChatMediaAutoRouter.shouldScanPageElements("Read this invoice and chart"))
        assertFalse(ChatMediaAutoRouter.shouldScanPageElements("What breed is this dog?"))
        assertFalse(ChatMediaAutoRouter.shouldScanPageElements(""))
    }

    @Test
    fun nvidiaCatalogSummaryDetectsHostedCapabilities() {
        val sample = """
            {"data":[
              {"id":"nvidia/llama-3.3-nemotron-super-49b-v1"},
              {"id":"nvidia/riva-translate-4b-instruct-v2"},
              {"id":"nvidia/cosmos3-nano-reasoner"}
            ]}
        """.trimIndent()
        val summary = ApiKeyChecker.summarizeNvidiaModels(sample)
        assertTrue(summary.contains("Nemotron chat"))
        assertTrue(summary.contains("Riva Translate"))
        assertTrue(summary.contains("Cosmos Reasoner"))
        assertTrue(summary.contains("Live catalog"))
        assertTrue(summary.contains("does not prove"))
        assertFalse(summary.contains("Page Elements v3 endpoints"))
        assertFalse(summary.contains("FLUX.2 Klein & Page Elements"))
    }

    @Test
    fun qwenCheckUrlDerivationAndEmptyKeyGuard() {
        assertEquals(
            "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/models",
            ApiKeyChecker.qwenCheckUrlFor("https://dashscope-intl.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation")
        )
        assertEquals(
            "https://my-nim.example.com/v1/models",
            ApiKeyChecker.qwenCheckUrlFor("https://my-nim.example.com/v1/images/edits")
        )
        val emptyResult = ApiKeyChecker.checkQwenImageEdit("", "https://dashscope-intl.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation")
        assertFalse(emptyResult.accepted)
    }
}