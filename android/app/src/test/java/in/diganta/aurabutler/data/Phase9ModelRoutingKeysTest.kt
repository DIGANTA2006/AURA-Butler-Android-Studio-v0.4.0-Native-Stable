package `in`.diganta.aurabutler.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase9ModelRoutingKeysTest {

    @Test
    fun resolveKeyUsesOverrideWhenPresentAndFallsBackToMaster() {
        assertEquals(
            "nvapi-override",
            ModelRoutingKeyStore.resolveKey("  nvapi-override  ", "nvapi-master")
        )
        assertEquals(
            "nvapi-master",
            ModelRoutingKeyStore.resolveKey("   ", "  nvapi-master ")
        )
        assertEquals(
            "",
            ModelRoutingKeyStore.resolveKey("", "")
        )
    }

    @Test
    fun defaultNimEndpointsAreHttps() {
        assertTrue(ModelRoutingKeyStore.DEFAULT_SPEECH_NIM_ENDPOINT.startsWith("https://"))
        assertTrue(ModelRoutingKeyStore.DEFAULT_FOURCASTNET_ENDPOINT.startsWith("https://"))
        assertTrue(NemotronPageElementsClient.ENDPOINT.startsWith("https://"))
    }
}