package `in`.diganta.aurabutler.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * One read-only request per key to confirm the provider accepts it.
 * Call from a background thread only. Keys are never logged, and error text never echoes a key.
 */
object ApiKeyChecker {
    enum class Service(val label: String) {
        GEMINI("Gemini"),
        GROQ("Groq"),
        NVIDIA("NVIDIA Nemotron"),
        PRIVATE_CHAT("Private OpenAI-compatible chat"),
        GNEWS("GNews"),
        YOUTUBE("YouTube Data API"),
        OPENAI("OpenAI")
    }

    data class Result(val accepted: Boolean, val message: String)

    private const val TIMEOUT_MS = 8_000
    private const val MAX_CATALOG_BYTES = 1_500_000

    fun check(service: Service, key: String, endpoint: String = ""): Result {
        val value = key.trim()
        if (value.isEmpty()) return Result(false, "No key entered yet.")
        val target = targetUrl(service, value, endpoint)
            ?: return Result(false, "Save an https private endpoint that ends in /v1/chat/completions first.")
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
                val code = connection.responseCode
                if (service == Service.NVIDIA && code in 200..299) {
                    val body = runCatching {
                        connection.inputStream.use { readTextLimited(it) }
                    }.getOrDefault("")
                    val caps = summarizeNvidiaModels(body)
                    return Result(true, "NVIDIA accepted this key. $caps")
                }
                interpret(service, code)
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            Result(false, "Could not reach ${service.label}. Check the connection and try again.")
        }
    }

    /**
     * Checks a Qwen Image Edit key against either Alibaba Cloud DashScope or a custom
     * OpenAI-compatible /v1/images/edits NIM/partner endpoint.
     */
    fun checkQwenImageEdit(key: String, endpoint: String): Result {
        val value = key.trim()
        if (value.isEmpty()) return Result(false, "No Qwen Image Edit key entered yet.")
        val target = qwenCheckUrlFor(endpoint)
            ?: return Result(false, "Qwen Edit endpoint must start with https://.")
        return try {
            val connection = URL(target).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Authorization", "Bearer $value")
                val code = connection.responseCode
                when {
                    code in 200..299 -> Result(true, "Qwen Image Edit key accepted by endpoint.")
                    code == 429 -> Result(true, "Qwen Image Edit key recognized (currently rate-limited).")
                    code == 401 || code == 403 -> Result(false, "Qwen Image Edit rejected this key (HTTP $code). Check the key.")
                    code == 404 || code == 405 -> Result(false, "Endpoint reached (HTTP $code), but /models is not exposed. Test directly with Edit photo.")
                    else -> Result(false, "Qwen Image Edit endpoint returned HTTP $code.")
                }
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            Result(false, "Could not reach the Qwen Image Edit endpoint. Check URL and connection.")
        }
    }

    /** Pure Kotlin parser summarizing active capabilities from NVIDIA's /v1/models JSON body. */
    fun summarizeNvidiaModels(modelsJson: String): String {
        val lower = modelsJson.lowercase(Locale.US)
        if (!lower.contains("\"id\"")) {
            return "The NVIDIA catalogue did not return model IDs. This confirms only that the catalogue endpoint answered; test each specialist inference endpoint separately."
        }
        val active = mutableListOf<String>()
        if (lower.contains("nemotron")) active += "Nemotron chat"
        if (lower.contains("riva-translate")) active += "Riva Translate"
        if (lower.contains("cosmos") && lower.contains("reason")) active += "Cosmos Reasoner"
        else if (lower.contains("cosmos")) active += "Cosmos"
        val catalogText = if (active.isEmpty()) {
            "Catalog reachable"
        } else {
            "Live catalog: ${active.joinToString(", ")}"
        }
        return "$catalogText. Catalogue visibility does not prove FLUX, Riva, Page Elements, or Cosmos inference entitlement; run their separate model tests."
    }

    fun qwenCheckUrlFor(endpoint: String): String? {
        val clean = endpoint.trim().trimEnd('/')
        if (!clean.startsWith("https://")) return null
        val lower = clean.lowercase(Locale.US)
        return when {
            lower.contains("dashscope-intl.aliyuncs.com") ->
                "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/models"
            lower.contains("dashscope.aliyuncs.com") ->
                "https://dashscope.aliyuncs.com/compatible-mode/v1/models"
            clean.endsWith("/images/edits") ->
                clean.removeSuffix("/images/edits") + "/models"
            clean.endsWith("/v1") ->
                "$clean/models"
            else -> clean
        }
    }

    private fun targetUrl(service: Service, key: String, endpoint: String): String? = when (service) {
        Service.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1"
        Service.GROQ -> "https://api.groq.com/openai/v1/models"
        Service.NVIDIA -> "https://integrate.api.nvidia.com/v1/models"
        Service.OPENAI -> "https://api.openai.com/v1/models"
        Service.PRIVATE_CHAT -> modelsUrlFor(endpoint)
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
        code == 404 && service == Service.PRIVATE_CHAT -> Result(false, "The private endpoint did not answer /v1/models. Check the endpoint address.")
        else -> Result(false, "${service.label} answered HTTP $code, so the key was not confirmed.")
    }

    private fun readTextLimited(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8_192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            val allow = minOf(n, MAX_CATALOG_BYTES - total)
            if (allow > 0) {
                out.write(buf, 0, allow)
                total += allow
            }
            if (total >= MAX_CATALOG_BYTES) break
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}