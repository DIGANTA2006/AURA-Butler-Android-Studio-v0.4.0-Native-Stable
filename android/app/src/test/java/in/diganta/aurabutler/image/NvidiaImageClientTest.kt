package `in`.diganta.aurabutler.image

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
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

        assertEquals("A red kite flying in a blue sky", body.getString("prompt"))
        assertEquals(1, body.getInt("samples"))
        assertEquals(4, body.getInt("steps"))
        assertTrue(body.getInt("width") in setOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344))
        assertTrue(body.getInt("height") in setOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344))
        assertFalse("Undocumented seed is not sent to the hosted FLUX endpoint", body.has("seed"))
        assertFalse(body.has("mode"))
        assertFalse(body.has("cfg_scale"))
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
