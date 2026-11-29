package `in`.diganta.aurabutler.image

import android.util.Base64
import `in`.diganta.aurabutler.data.SafeHttpClient
import org.json.JSONObject
import java.io.IOException

/** FLUX.1 schnell on NVIDIA's hosted API. Fast, and it uses the same key as chat and vision. */
object NvidiaImageClient {
    private const val ENDPOINT = "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-schnell"
    private const val USER_AGENT = "AURA-Butler-Android/0.20.0"
    private const val STEPS = 4

    fun generate(apiKey: String, request: ImageRequest): ByteArray {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Add your NVIDIA API key in Settings first." }
        val body = JSONObject()
            .put("prompt", request.prompt)
            .put("width", request.width)
            .put("height", request.height)
            .put("seed", request.seed ?: (System.currentTimeMillis() % 1_000_000L))
            .put("steps", STEPS)
        val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
            endpoint = ENDPOINT,
            body = body.toString(),
            bearerToken = key,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 120_000,
            maxResponseBytes = 12 * 1024 * 1024,
            maxRedirects = 3
        )
        if (response.status !in 200..299) {
            throw IOException("NVIDIA image service returned HTTP ${response.status}.")
        }
        val json = JSONObject(response.body)
        val fromArtifacts = json.optJSONArray("artifacts")?.optJSONObject(0)?.optString("base64").orEmpty()
        val encoded = fromArtifacts.ifBlank { json.optString("image") }
        if (encoded.isBlank()) throw IOException("NVIDIA image service returned no picture.")
        return Base64.decode(encoded.substringAfter("base64,", encoded), Base64.DEFAULT)
    }
}