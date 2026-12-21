package `in`.diganta.aurabutler.data

/**
 * Validates NVIDIA API key format.
 * Single-provider configuration: Nemotron 3 Ultra powers all features.
 */
object NvidiaApiKeyValidator {

    data class Result(
        val isValid: Boolean,
        val error: String?
    )

    /**
     * Validates an NVIDIA API key.
     * Expected format: starts with "nvapi-" or is 56+ characters long.
     */
    fun validate(key: String): Result {
        val trimmed = key.trim()
        if (trimmed.isBlank()) {
            return Result(true, null) // Empty is valid (clearing key)
        }
        if (trimmed.startsWith("nvapi-") || trimmed.length >= 56) {
            return Result(true, null)
        }
        return Result(
            false,
            "Unrecognized NVIDIA API key format. Expected key starting with 'nvapi-' (e.g., nvapi-xxxx...)."
        )
    }
}