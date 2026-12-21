package `in`.diganta.aurabutler.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class NvidiaCosmosVideoClientTest {
    @Test
    fun buildsTheDocumentedTextToVideoRequest() {
        val body = NvidiaCosmosVideoClient.buildRequestBody(
            prompt = "A blue sphere slowly rotates on a white background.",
            inputVideoBytes = null,
            resolution = "256_16_9",
            numFrames = 25,
            inferenceSteps = 1,
            guidanceScale = 1,
            fps = 1
        )

        assertEquals("text2video", body.getString("model_mode"))
        assertEquals("256_16_9", body.getString("resolution"))
        assertEquals(25, body.getInt("num_frames"))
        assertEquals(1, body.getInt("num_inference_steps"))
        assertEquals(1, body.getInt("guidance_scale"))
        assertEquals(1, body.getInt("fps"))
        assertFalse(body.has("input_reference"))
    }

    @Test
    fun rejectsUnsupportedResolutionAndFrameCountsBeforeNetworkAccess() {
        val invalidResolution = runCatching {
            NvidiaCosmosVideoClient.buildRequestBody(
                prompt = "A blue sphere rotates.",
                inputVideoBytes = null,
                resolution = "720_16_9",
                numFrames = 25,
                inferenceSteps = 1,
                guidanceScale = 1,
                fps = 1
            )
        }.exceptionOrNull()
        val invalidFrames = runCatching {
            NvidiaCosmosVideoClient.buildRequestBody(
                prompt = "A blue sphere rotates.",
                inputVideoBytes = null,
                resolution = "256_16_9",
                numFrames = 24,
                inferenceSteps = 1,
                guidanceScale = 1,
                fps = 1
            )
        }.exceptionOrNull()

        assertTrue(invalidResolution is IllegalArgumentException)
        assertTrue(invalidFrames is IllegalArgumentException)
    }

    @Test
    fun rejectsWhitespaceOnlyOrTooShortPromptsBeforeNetworkAccess() {
        for (prompt in listOf("", "short")) {
            val error = runCatching {
                NvidiaCosmosVideoClient.buildRequestBody(
                    prompt = prompt,
                    inputVideoBytes = null,
                    resolution = "256_16_9",
                    numFrames = 25,
                    inferenceSteps = 1,
                    guidanceScale = 1,
                    fps = 1
                )
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        }
    }
}
