package `in`.diganta.aurabutler.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * One read-only request per key to confirm the provider accepts it.
 * Call from a background thread only. Keys are never logged, and error text never echoes a key.
 */
object ApiKeyChecker {
    enum class Service(val label: String) {
        GEMINI("Gemini"),
        GROQ("Groq"),
        NVIDIA("NVIDIA Nemotron"),
        LOCAL_QWEN("Modal Qwen (private chat)"),
        GNEWS("GNews"),
        YOUTUBE("YouTube Data API"),
        OPENAI("OpenAI")
    }

    data class Result(val accepted: Boolean, val message: String)

    private const val TIMEOUT_MS = 8_000

    fun check(service: Service, key: String, endpoint: String = ""): Result {
        val value = key.trim()
        if (value.isEmpty()) return Result(false, "No key entered yet.")
        val target = targetUrl(service, value, endpoint)
            ?: return Result(false, "Save an https Modal endpoint that ends in /v1/chat/completions first.")
        return try {
            val connection = URL(target).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                headersFor(service, value).forEach { (name, header) ->
                    connection.setRequestProperty(name, header)
                }
                interpret(service, connection.responseCode)
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            Result(false, "Could not reach ${service.label}. Check the connection and try again.")
        }
    }

    private fun targetUrl(service: Service, key: String, endpoint: String): String? = when (service) {
        Service.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1"
        Service.GROQ -> "https://api.groq.com/openai/v1/models"
        Service.NVIDIA -> "https://integrate.api.nvidia.com/v1/models"
        Service.OPENAI -> "https://api.openai.com/v1/models"
        Service.LOCAL_QWEN -> modelsUrlFor(endpoint)
        Service.GNEWS -> "https://gnews.io/api/v4/top-headlines?lang=en&max=1&token=${encode(key)}"
        Service.YOUTUBE -> "https://www.googleapis.com/youtube/v3/videos?part=id&id=dQw4w9WgXcQ&key=${encode(key)}"
    }

    /** Turns the chat endpoint into its OpenAI-compatible model list, e.g. .../v1/chat/completions -> .../v1/models. */
    private fun modelsUrlFor(endpoint: String): String? {
        val base = endpoint.trim().trimEnd('/')
        if (!base.startsWith("https://")) return null
        return when {
            base.endsWith("/chat/completions") -> base.removeSuffix("/chat/completions") + "/models"
            base.endsWith("/v1") -> "$base/models"
            else -> null
        }
    }

    private fun headersFor(service: Service, key: String): Map<String, String> = when (service) {
        Service.GEMINI -> mapOf("x-goog-api-key" to key)
        Service.GNEWS, Service.YOUTUBE -> emptyMap()
        else -> mapOf("Authorization" to "Bearer $key")
    }

    private fun interpret(service: Service, code: Int): Result = when {
        code in 200..299 -> Result(true, "${service.label} accepted this key.")
        code == 429 -> Result(true, "${service.label} recognised the key but is rate-limiting requests right now.")
        code == 401 || code == 403 -> Result(false, "${service.label} rejected this key (HTTP $code). Check that the whole key was pasted.")
        code == 400 && service == Service.YOUTUBE -> Result(false, "YouTube Data API rejected this key. Check that the whole key was pasted.")
        code == 404 && service == Service.LOCAL_QWEN -> Result(false, "The Modal endpoint did not answer /v1/models. Check the endpoint address.")
        else -> Result(false, "${service.label} answered HTTP $code, so the key was not confirmed.")
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}