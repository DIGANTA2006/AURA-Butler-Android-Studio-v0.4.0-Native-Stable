package `in`.diganta.aurabutler.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageRoutingTest {
    @Test
    fun autoPrefersNvidiaThenModalThenOpenAiThenFree() {
        assertEquals(ImageProvider.NVIDIA, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = true, modalReady = true, openAiReady = true))
        assertEquals(ImageProvider.MODAL_GPU, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = false, modalReady = true, openAiReady = true))
        assertEquals(ImageProvider.OPENAI, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = false, modalReady = false, openAiReady = true))
        assertEquals(ImageProvider.FREE, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = false, modalReady = false, openAiReady = false))
    }

    @Test
    fun autoProviderCandidatesFallbackInPriorityOrder() {
        assertEquals(
            listOf(ImageProvider.NVIDIA, ImageProvider.MODAL_GPU, ImageProvider.OPENAI),
            ImageRouting.providerCandidates(ImageProvider.AUTO, nvidiaReady = true, modalReady = true, openAiReady = true)
        )
        assertEquals(
            listOf(ImageProvider.FREE),
            ImageRouting.providerCandidates(ImageProvider.AUTO, nvidiaReady = false, modalReady = false, openAiReady = false)
        )
    }

    @Test
    fun explicitChoiceDoesNotFallbackToAnotherProvider() {
        assertEquals(
            listOf(ImageProvider.NVIDIA),
            ImageRouting.providerCandidates(ImageProvider.NVIDIA, nvidiaReady = true, modalReady = true, openAiReady = true)
        )
    }

    @Test
    fun explicitChoiceIsKeptEvenWhenAnotherIsReady() {
        assertEquals(ImageProvider.OPENAI, ImageRouting.pickProvider(ImageProvider.OPENAI, nvidiaReady = true, modalReady = true, openAiReady = true))
        assertEquals(ImageProvider.MODAL_GPU, ImageRouting.pickProvider(ImageProvider.MODAL_GPU, nvidiaReady = true, modalReady = true, openAiReady = false))
        assertEquals(ImageProvider.FREE, ImageRouting.pickProvider(ImageProvider.FREE, nvidiaReady = true, modalReady = true, openAiReady = true))
    }

    @Test
    fun promptMustHaveAtLeastThreeCharacters() {
        assertFalse(ImageRouting.isValidPrompt("ab"))
        assertTrue(ImageRouting.isValidPrompt("a red bicycle"))
    }

    @Test
    fun detectsJpegAndPngFromTheFirstBytes() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        assertEquals("image/jpeg", ImageRouting.mimeFor(jpeg))
        assertEquals("image/png", ImageRouting.mimeFor(png))
        assertEquals("jpg", ImageRouting.extensionFor("image/jpeg"))
    }
}