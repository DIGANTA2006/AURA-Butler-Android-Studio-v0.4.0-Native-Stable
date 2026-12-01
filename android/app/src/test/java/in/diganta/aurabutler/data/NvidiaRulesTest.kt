package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NvidiaRulesTest {
    @Test
    fun keyIsRequiredAndChatNeedsCloudAiOnAutomatic() {
        val none = ButlerSettings()
        assertFalse(NvidiaRules.hasKey(none))
        val keyed = none.copy(nvidiaApiKey = "nvapi-test", aiEnabled = true)
        assertTrue(NvidiaRules.hasKey(keyed))
        assertTrue(NvidiaRules.isChatReady(keyed))
        assertFalse(NvidiaRules.isChatReady(keyed.copy(aiEnabled = false)))
        assertFalse(NvidiaRules.isChatReady(keyed.copy(aiProvider = "local")))
    }

    @Test
    fun taskApisUseSavedNvidiaKeyEvenWhenAnotherChatProviderIsSelected() {
        val keyed = ButlerSettings().copy(
            nvidiaApiKey = "nvapi-test",
            aiEnabled = true,
            aiProvider = "gemini"
        )
        assertTrue(NvidiaRules.isTaskApiReady(keyed))
        assertFalse(NvidiaRules.isChatReady(keyed))
        assertFalse(NvidiaRules.isTaskApiReady(keyed.copy(operatingMode = `in`.diganta.aurabutler.runtime.OperatingMode.DEVICE_ONLY)))
    }

    @Test
    fun onlyNvidiaModelIdsReachNvidia() {
        assertEquals(NvidiaRules.CHAT_MODEL, NvidiaRules.chatModel("openai/gpt-oss-20b"))
        assertEquals("nvidia/nemotron-3-ultra-550b-a55b", NvidiaRules.chatModel("nvidia/nemotron-3-ultra-550b-a55b"))
    }

    @Test
    fun cosmosReasonerIsPreferredOnlyWhenTheCatalogueContainsIt() {
        assertEquals(
            NvidiaRules.COSMOS_REASONER_MODEL,
            NvidiaRules.pickVisionModel(listOf("nvidia/nemotron-nano-12b-v2-vl", NvidiaRules.COSMOS_REASONER_MODEL))
        )
        assertEquals(
            "nvidia/nemotron-nano-12b-v2-vl",
            NvidiaRules.pickVisionModel(listOf("nvidia/nemotron-nano-12b-v2-vl"))
        )
    }

    @Test
    fun visionModelIsChosenFromTheCatalogue() {
        assertEquals(
            "nvidia/nemotron-nano-12b-v2-vl",
            NvidiaRules.pickVisionModel(listOf("meta/llama-3.1-8b-instruct", "nvidia/nemotron-nano-12b-v2-vl"))
        )
        assertEquals(
            "meta/llama-3.2-11b-vision-instruct",
            NvidiaRules.pickVisionModel(listOf("meta/llama-3.2-11b-vision-instruct"))
        )
        assertNull(NvidiaRules.pickVisionModel(listOf("nvidia/nemotron-3-super-120b-a12b")))
    }
}