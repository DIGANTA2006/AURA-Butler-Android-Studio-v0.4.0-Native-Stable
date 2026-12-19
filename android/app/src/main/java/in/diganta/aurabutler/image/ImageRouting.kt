package `in`.diganta.aurabutler.image

import java.nio.charset.StandardCharsets

/** Image size presets. */
enum class ImageAspect(val label: String, val width: Int, val height: Int) {
    SQUARE_512("Square 512 (fastest)", 512, 512),
    SQUARE_1024("Square 1024", 1024, 1024),
    LANDSCAPE("Landscape 768x512", 768, 512),
    PORTRAIT("Portrait 512x768", 512, 768)
}

/** Pure rules for image generation: provider choice, prompt checks and file types. No Android APIs. */
object ImageRouting {
    const val MAX_PROMPT_CHARS = 500

    /** Explicit choices are kept as chosen. Auto prefers NVIDIA (one key), then OpenAI, then the free service. */
    fun pickProvider(
        choice: ImageProvider,
        nvidiaReady: Boolean,
        openAiReady: Boolean
    ): ImageProvider =
        when (choice) {
            ImageProvider.AUTO -> when {
                nvidiaReady -> ImageProvider.NVIDIA
                openAiReady -> ImageProvider.OPENAI
                else -> ImageProvider.FREE
            }
            else -> choice
        }

    /** Ordered fallbacks for Auto. Explicit provider choices never silently switch providers. */
    fun providerCandidates(
        choice: ImageProvider,
        nvidiaReady: Boolean,
        openAiReady: Boolean
    ): List<ImageProvider> = when (choice) {
        ImageProvider.AUTO -> buildList {
            if (nvidiaReady) add(ImageProvider.NVIDIA)
            if (openAiReady) add(ImageProvider.OPENAI)
            // Always retain a final no-key fallback, including when configured
            // providers are present but temporarily unavailable or misconfigured.
            add(ImageProvider.FREE)
        }
        else -> listOf(choice)
    }

    fun isValidPrompt(prompt: String): Boolean = prompt.trim().length in 3..MAX_PROMPT_CHARS

    fun mimeFor(bytes: ByteArray): String = when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
        bytes.size >= 12 && String(bytes, 0, 4, StandardCharsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, StandardCharsets.US_ASCII) == "WEBP" -> "image/webp"
        else -> throw IllegalArgumentException("Provider did not return a valid JPEG, PNG or WEBP image.")
    }

    fun extensionFor(mime: String): String = when (mime.lowercase()) {
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        else -> "png"
    }
}
