package `in`.diganta.aurabutler.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NvidiaImageClientTest {
    @Test
    fun requestContainsOnlyPublishedFluxGenerationFields() {
        val body = NvidiaImageClient.buildRequestBody(
            ImageRequest(
                prompt = "A red kite flying in a blue sky",
                width = 512,
                height = 512,
                steps = 4,
                seed = 123456L
            )
        )

        assertEquals("A red kite flying in a blue sky", body["prompt"])
        assertEquals(1, body["samples"])
        assertEquals(4, body["steps"])
        assertTrue((body.getValue("width") as Int) in setOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344))
        assertTrue((body.getValue("height") as Int) in setOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344))
        assertFalse("Undocumented seed is not sent to the hosted FLUX endpoint", "seed" in body)
        assertFalse("mode" in body)
        assertFalse("cfg_scale" in body)
    }

    @Test
    fun emptyPromptIsRejectedBeforeNetworkAccess() {
        val error = runCatching {
            NvidiaImageClient.buildRequestBody(
                ImageRequest("", 1024, 1024, 4, null)
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }
}
