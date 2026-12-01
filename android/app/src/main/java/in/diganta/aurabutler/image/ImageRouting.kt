package `in`.diganta.aurabutler.image

/** Image size presets. Modal GPU and OpenAI both accept these sizes. */
enum class ImageAspect(val label: String, val width: Int, val height: Int) {
    SQUARE_512("Square 512 (fastest)", 512, 512),
    SQUARE_1024("Square 1024", 1024, 1024),
    LANDSCAPE("Landscape 768x512", 768, 512),
    PORTRAIT("Portrait 512x768", 512, 768)
}

/** Pure rules for image generation: provider choice, prompt checks and file types. No Android APIs. */
object ImageRouting {
    const val MAX_PROMPT_CHARS = 500

    /** Explicit choices are kept as chosen. Auto prefers NVIDIA (one key), then Modal GPU, then OpenAI, then the free service. */
    fun pickProvider(
        choice: ImageProvider,
        nvidiaReady: Boolean,
        modalReady: Boolean,
        openAiReady: Boolean
    ): ImageProvider =
        when (choice) {
            ImageProvider.AUTO -> when {
                nvidiaReady -> ImageProvider.NVIDIA
                modalReady -> ImageProvider.MODAL_GPU
                openAiReady -> ImageProvider.OPENAI
                else -> ImageProvider.FREE
            }
            else -> choice
        }

    /** Ordered fallbacks for Auto. Explicit provider choices never silently switch providers. */
    fun providerCandidates(
        choice: ImageProvider,
        nvidiaReady: Boolean,
        modalReady: Boolean,
        openAiReady: Boolean
    ): List<ImageProvider> = when (choice) {
        ImageProvider.AUTO -> buildList {
            if (nvidiaReady) add(ImageProvider.NVIDIA)
            if (modalReady) add(ImageProvider.MODAL_GPU)
            if (openAiReady) add(ImageProvider.OPENAI)
            if (!nvidiaReady && !modalReady && !openAiReady) add(ImageProvider.FREE)
        }
        else -> listOf(choice)
    }

    fun isValidPrompt(prompt: String): Boolean = prompt.trim().length in 3..MAX_PROMPT_CHARS

    fun mimeFor(bytes: ByteArray): String =
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) "image/jpeg" else "image/png"

    fun extensionFor(mime: String): String = if (mime == "image/jpeg") "jpg" else "png"
}