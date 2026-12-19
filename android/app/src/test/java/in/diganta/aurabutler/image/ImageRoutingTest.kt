package `in`.diganta.aurabutler.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageRoutingTest {
    @Test
    fun autoPrefersNvidiaThenOpenAiThenFree() {
        assertEquals(ImageProvider.NVIDIA, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = true, openAiReady = true))
        assertEquals(ImageProvider.OPENAI, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = false, openAiReady = true))
        assertEquals(ImageProvider.FREE, ImageRouting.pickProvider(ImageProvider.AUTO, nvidiaReady = false, openAiReady = false))
    }

    @Test
    fun autoProviderCandidatesFallbackInPriorityOrder() {
        assertEquals(
            listOf(ImageProvider.NVIDIA, ImageProvider.OPENAI, ImageProvider.FREE),
            ImageRouting.providerCandidates(ImageProvider.AUTO, nvidiaReady = true, openAiReady = true)
        )
        assertEquals(
            listOf(ImageProvider.FREE),
            ImageRouting.providerCandidates(ImageProvider.AUTO, nvidiaReady = false, openAiReady = false)
        )
    }

    @Test
    fun autoAlwaysKeepsFreeAsFinalFallbackWhenConfiguredProvidersFail() {
        assertEquals(
            listOf(ImageProvider.NVIDIA, ImageProvider.FREE),
            ImageRouting.providerCandidates(ImageProvider.AUTO, nvidiaReady = true, openAiReady = false)
        )
    }

    @Test
    fun explicitChoiceDoesNotFallbackToAnotherProvider() {
        assertEquals(
            listOf(ImageProvider.NVIDIA),
            ImageRouting.providerCandidates(ImageProvider.NVIDIA, nvidiaReady = true, openAiReady = true)
        )
    }

    @Test
    fun explicitChoiceIsKeptEvenWhenAnotherIsReady() {
        assertEquals(ImageProvider.OPENAI, ImageRouting.pickProvider(ImageProvider.OPENAI, nvidiaReady = true, openAiReady = true))
        assertEquals(ImageProvider.FREE, ImageRouting.pickProvider(ImageProvider.FREE, nvidiaReady = true, openAiReady = true))
    }

    @Test
    fun promptMustHaveAtLeastThreeCharacters() {
        assertFalse(ImageRouting.isValidPrompt("ab"))
        assertTrue(ImageRouting.isValidPrompt("a red bicycle"))
    }

    @Test
    fun detectsWebpAndRejectsUnknownImagePayloads() {
        val webp = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x45, 0x42, 0x50)
        assertEquals("image/webp", ImageRouting.mimeFor(webp))
        assertEquals("webp", ImageRouting.extensionFor("image/webp"))
        assertTrue(runCatching { ImageRouting.mimeFor(byteArrayOf(1, 2, 3, 4)) }.isFailure)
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