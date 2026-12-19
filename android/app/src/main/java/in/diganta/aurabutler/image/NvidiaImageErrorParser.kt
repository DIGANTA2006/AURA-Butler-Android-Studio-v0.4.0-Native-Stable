package `in`.diganta.aurabutler.image

/** Converts NVIDIA's FastAPI/Pydantic validation payload into a short user-facing message. */
object NvidiaImageErrorParser {
    // Match each validation item's location and following message without assuming
    // the object has no nested `ctx` or `input` objects.
    private val itemPattern = Regex(
        """"loc"\s*:\s*\[([^]]*)\][\s\S]*?"msg"\s*:\s*"((?:\\.|[^"\\])*)"""
    )
    private val quotedFieldPattern = Regex("\"([^\"]+)\"")

    fun describeValidation(responseBody: String): String {
        val details = itemPattern.findAll(responseBody).mapNotNull { match ->
            val location = match.groupValues[1]
            val message = match.groupValues[2]
                .replace("\\\"", "\"")
                .replace("\\n", " ")
                .replace("\\r", " ")
                .trim()
            val field = quotedFieldPattern.findAll(location).lastOrNull()?.groupValues?.getOrNull(1)
                ?: "request"
            if (message.isBlank()) null else "$field: $message"
        }.distinct().take(3).toList()

        return if (details.isNotEmpty()) {
            "NVIDIA FLUX rejected the request: ${details.joinToString("; ")}."
        } else {
            "NVIDIA FLUX rejected the request (HTTP 422). Check the prompt and image settings."
        }
    }
}
