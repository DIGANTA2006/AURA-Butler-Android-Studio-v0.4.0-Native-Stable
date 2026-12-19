package `in`.diganta.aurabutler.image

import android.util.Base64
import `in`.diganta.aurabutler.data.SafeHttpClient
import org.json.JSONObject
import java.io.IOException

/** FLUX.2 Klein 4B hosted NIM endpoint. Uses the same encrypted NVIDIA key as Nemotron. */
object NvidiaImageClient {
    private const val ENDPOINT = "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.2-klein-4b"
    private const val USER_AGENT = "AURA-Butler-Android/0.21.0"
    private const val STEPS = 4
    private val supportedDimensions = intArrayOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344)

    fun generate(apiKey: String, request: ImageRequest): ByteArray {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Add your NVIDIA API key in Settings first." }
        val (width, height) = nearestSupportedDimensions(request.width, request.height)
        val seed = ((request.seed ?: (System.currentTimeMillis() % Int.MAX_VALUE)).coerceAtLeast(0L) % Int.MAX_VALUE).toInt()
        // `mode` and `cfg_scale` are optional in the published FLUX.2 Klein
        // contract. Omit them: the live endpoint has returned 422 for both
        // explicit fields on some deployments (extra_forbidden for mode and
        // a cfg_scale minimum validation mismatch).
        val body = JSONObject()
            .put("prompt", request.prompt.trim().take(10_000))
            .put("width", width)
            .put("height", height)
            .put("samples", 1)
            .put("seed", seed)
            .put("steps", request.steps.coerceIn(1, STEPS))
        val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
            endpoint = ENDPOINT,
            body = body.toString(),
            bearerToken = key,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 120_000,
            maxResponseBytes = 8 * 1024 * 1024,
            maxRedirects = 3
        )
        if (response.status !in 200..299) {
            throw IOException(
                when (response.status) {
                    401, 403 -> "NVIDIA FLUX rejected the saved API key."
                    404 -> "FLUX.2 Klein endpoint was not found for this NVIDIA key."
                    429 -> "NVIDIA FLUX is rate-limited or temporarily busy."
                    422 -> NvidiaImageErrorParser.describeValidation(response.body)
                    else -> "NVIDIA FLUX returned HTTP ${response.status}."
                }
            )
        }
        val json = JSONObject(response.body)
        val artifact = json.optJSONArray("artifacts")?.optJSONObject(0)
        val finishReason = artifact?.optString("finishReason").orEmpty()
        if (finishReason.equals("CONTENT_FILTERED", ignoreCase = true)) {
            throw IOException("NVIDIA's image safety filter did not allow that prompt.")
        }
        if (finishReason.equals("ERROR", ignoreCase = true)) {
            throw IOException("NVIDIA FLUX could not generate this image. Try a shorter prompt.")
        }
        val encoded = artifact?.optString("base64").orEmpty()
        if (encoded.isBlank()) throw IOException("NVIDIA FLUX returned no picture.")
        return try {
            Base64.decode(encoded.substringAfter("base64,", encoded), Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            throw IOException("NVIDIA FLUX returned an invalid image payload.")
        }
    }

    /** Selects a supported width/height pair while preserving the requested aspect ratio. */
    fun nearestSupportedDimensions(requestedWidth: Int, requestedHeight: Int): Pair<Int, Int> {
        val safeWidth = requestedWidth.coerceAtLeast(1)
        val safeHeight = requestedHeight.coerceAtLeast(1)
        val targetRatio = safeWidth.toDouble() / safeHeight.toDouble()
        return supportedDimensions.asSequence()
            .flatMap { width -> supportedDimensions.asSequence().map { height -> width to height } }
            .minWithOrNull(
                compareBy<Pair<Int, Int>>(
                    { kotlin.math.abs(kotlin.math.ln((it.first.toDouble() / it.second.toDouble()) / targetRatio)) },
                    { kotlin.math.abs(it.first - safeWidth) + kotlin.math.abs(it.second - safeHeight) }
                )
            ) ?: (1024 to 1024)
    }

    /** Kept for compatibility with existing callers and the legacy unit test. */
    fun nearestSupportedDimension(value: Int): Int {
        val requested = value.coerceIn(supportedDimensions.first(), supportedDimensions.last())
        return supportedDimensions.minBy { kotlin.math.abs(it - requested) }
    }
}