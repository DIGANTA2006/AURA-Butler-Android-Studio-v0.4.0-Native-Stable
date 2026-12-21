package `in`.diganta.aurabutler.data

/**
 * Canonical provider URLs. Catalogue endpoints are separate from inference endpoints:
 * listing available models does not invoke a model or grant inference access.
 */
object ProviderEndpoints {
    const val GEMINI_MODELS = "https://generativelanguage.googleapis.com/v1beta/models"
    const val GROQ_MODELS = "https://api.groq.com/openai/v1/models"
    const val GROQ_CHAT_COMPLETIONS = "https://api.groq.com/openai/v1/chat/completions"

    const val GNEWS_TOP_HEADLINES = "https://gnews.io/api/v4/top-headlines"
    const val GNEWS_SEARCH = "https://gnews.io/api/v4/search"
    const val YOUTUBE_SEARCH = "https://www.googleapis.com/youtube/v3/search"

    const val NVIDIA_MODELS = "https://integrate.api.nvidia.com/v1/models"
    const val NVIDIA_CHAT_COMPLETIONS = "https://integrate.api.nvidia.com/v1/chat/completions"
    const val NVIDIA_FLUX_KLEIN_4B = "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.2-klein-4b"
    const val NVIDIA_COSMOS3_NANO = "https://ai.api.nvidia.com/v1/cosmos/nvidia/cosmos3-nano"
    const val NVIDIA_PAGE_ELEMENTS_V3 = "https://ai.api.nvidia.com/v1/cv/nvidia/nemotron-page-elements-v3"
    const val NVIDIA_FOURCASTNET = "https://climate.api.nvidia.com/v1/nvidia/fourcastnet"

    fun geminiGenerateContent(model: String): String =
        "${GEMINI_MODELS}/${model.trim()}:generateContent"

    fun geminiStreamGenerateContent(model: String): String =
        "${GEMINI_MODELS}/${model.trim()}:streamGenerateContent?alt=sse"
}
