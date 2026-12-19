package `in`.diganta.aurabutler.data

/**
 * Validates API key formats and detects misplaced keys.
 * Provides auto-migration suggestions when a key is entered in the wrong field.
 */
object ApiKeyValidator {

    data class Result(
        val isValid: Boolean,
        val detectedProvider: String?,     // "gemini", "groq", "nvidia", "openai"
        val suggestedField: String?,       // Settings field name: "geminiApiKey", "groqApiKey", "nvidiaApiKey", "localAiApiKey"
        val displayName: String?,          // Human-readable: "Gemini", "Groq", "NVIDIA Nemotron", "OpenAI-compatible"
        val error: String?
    )

    /**
     * Validates an API key against known provider formats.
     * @param key The API key to validate
     * @param currentField The settings field where the key was entered (e.g., "geminiApiKey")
     * @return Result with validation status and auto-migration suggestion if misplaced
     */
    fun validate(key: String, currentField: String): Result {
        val trimmed = key.trim()
        if (trimmed.isBlank()) {
            return Result(true, null, null, null, null) // Empty is valid (clearing key)
        }

        return when {
            // Google Gemini: starts with "AIza" or 39+ char base64-like
            trimmed.startsWith("AIza") || (trimmed.length >= 39 && trimmed.all { it.isLetterOrDigit() || it in "-_" }) -> {
                val isCorrectField = currentField == "geminiApiKey"
                Result(
                    isValid = true,
                    detectedProvider = "gemini",
                    suggestedField = if (isCorrectField) null else "geminiApiKey",
                    displayName = "Gemini",
                    error = if (isCorrectField) null else "This key looks like a Google Gemini API key. It should go in the Gemini API Key field."
                )
            }
            // Groq: starts with "gsk_"
            trimmed.startsWith("gsk_") -> {
                val isCorrectField = currentField == "groqApiKey"
                Result(
                    isValid = true,
                    detectedProvider = "groq",
                    suggestedField = if (isCorrectField) null else "groqApiKey",
                    displayName = "Groq",
                    error = if (isCorrectField) null else "This key looks like a Groq API key. It should go in the Groq API Key field."
                )
            }
            // NVIDIA: starts with "nvapi-" or 56+ char
            trimmed.startsWith("nvapi-") || (trimmed.length >= 56 && trimmed.all { it.isLetterOrDigit() || it in "-_" }) -> {
                val isCorrectField = currentField == "nvidiaApiKey"
                Result(
                    isValid = true,
                    detectedProvider = "nvidia",
                    suggestedField = if (isCorrectField) null else "nvidiaApiKey",
                    displayName = "NVIDIA Nemotron",
                    error = if (isCorrectField) null else "This key looks like an NVIDIA API key. It should go in the NVIDIA API Key field."
                )
            }
            // OpenAI / OpenAI-compatible: starts with "sk-" or "sk-proj-"
            trimmed.startsWith("sk-") || trimmed.startsWith("sk-proj-") -> {
                val isCorrectField = currentField == "localAiApiKey"
                Result(
                    isValid = true,
                    detectedProvider = "openai",
                    suggestedField = if (isCorrectField) null else "localAiApiKey",
                    displayName = "OpenAI-compatible",
                    error = if (isCorrectField) null else "This key looks like an OpenAI API key. It should go in the Local/OpenAI-compatible API Key field."
                )
            }
            // Unknown format
            else -> Result(
                isValid = false,
                detectedProvider = null,
                suggestedField = null,
                displayName = null,
                error = "Unrecognized API key format. Expected: Gemini (AIza...), Groq (gsk_...), NVIDIA (nvapi-...), or OpenAI (sk-...)"
            )
        }
    }

    /**
     * Validates all API key fields in settings and returns a map of field -> validation result.
     * Useful for batch validation in Settings screen.
     */
    fun validateAll(settings: `in`.diganta.aurabutler.model.ButlerSettings): Map<String, Result> {
        return mapOf(
            "geminiApiKey" to validate(settings.geminiApiKey, "geminiApiKey"),
            "groqApiKey" to validate(settings.groqApiKey, "groqApiKey"),
            "nvidiaApiKey" to validate(settings.nvidiaApiKey, "nvidiaApiKey"),
            "localAiApiKey" to validate(settings.localAiApiKey, "localAiApiKey")
        )
    }

    /**
     * Checks if any API key is misplaced (entered in wrong field).
     * Returns a list of misplacement warnings for UI display.
     */
    fun findMisplacedKeys(settings: `in`.diganta.aurabutler.model.ButlerSettings): List<String> {
        val warnings = mutableListOf<String>()
        validateAll(settings).forEach { (field, result) ->
            if (result.isValid && result.suggestedField != null) {
                warnings.add(result.error ?: "API key in '$field' may belong in '${result.suggestedField}'")
            }
        }
        return warnings
    }
}