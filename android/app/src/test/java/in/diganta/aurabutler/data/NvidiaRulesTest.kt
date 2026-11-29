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
    fun onlyNvidiaModelIdsReachNvidia() {
        assertEquals(NvidiaRules.CHAT_MODEL, NvidiaRules.chatModel("openai/gpt-oss-20b"))
        assertEquals("nvidia/nemotron-3-ultra-550b-a55b", NvidiaRules.chatModel("nvidia/nemotron-3-ultra-550b-a55b"))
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