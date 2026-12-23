package `in`.diganta.aurabutler.image

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import `in`.diganta.aurabutler.data.SafeHttpClient
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Text-to-video and video-to-video editing using the NVIDIA Cosmos3 Nano hosted endpoint. */
object NvidiaCosmosVideoClient {
    private const val ENDPOINT = `in`.diganta.aurabutler.data.ProviderEndpoints.NVIDIA_COSMOS3_NANO
    private const val USER_AGENT = "AURA-Butler-Android/0.21.0"
    // Cosmos returns a base64 MP4 inside JSON; the HTTP body includes base64 overhead.
    private const val MAX_RESPONSE_BODY_BYTES = SafeHttpClient.MAX_ALLOWED_MEDIA_RESPONSE_BYTES
    private const val MAX_VIDEO_BYTES = 24 * 1024 * 1024
    // Base64 expands source MP4 bytes; keep the upload within the shared HTTP request cap.
    private const val MAX_INPUT_VIDEO_BYTES = 8 * 1024 * 1024
    internal const val READ_TIMEOUT_MS = 300_000

    suspend fun generateAndSave(
        context: Context,
        apiKey: String,
        prompt: String,
        inputVideoBytes: ByteArray? = null
    ): String {
        val body = buildRequestBody(
            prompt = prompt,
            inputVideoBytes = inputVideoBytes,
            resolution = "480_16_9",
            numFrames = 121,
            inferenceSteps = 35,
            guidanceScale = 6,
            fps = 24
        )
        val videoBytes = generateVideoBytes(apiKey, body)
        return saveVideo(context.applicationContext, videoBytes)
    }

    /**
     * Performs a small real Cosmos request to verify the video inference endpoint,
     * not just NVIDIA's general model catalogue. The generated MP4 is discarded.
     * This consumes an inference request and may use NVIDIA account quota.
     */
    suspend fun testAccess(apiKey: String): String {
        val body = buildRequestBody(
            prompt = "A simple blue sphere gently rotates on a plain white background. Keep the camera fixed.",
            inputVideoBytes = null,
            resolution = "256_16_9",
            numFrames = 25,
            inferenceSteps = 1,
            guidanceScale = 1,
            fps = 1
        )
        val bytes = generateVideoBytes(apiKey, body)
        return "Cosmos video inference succeeded. NVIDIA returned a " +
            (bytes.size / 1024) + " KB MP4 test clip (discarded)."
    }

    internal fun buildRequestBody(
        prompt: String,
        inputVideoBytes: ByteArray?,
        resolution: String,
        numFrames: Int,
        inferenceSteps: Int,
        guidanceScale: Int,
        fps: Int
    ): Map<String, Any> {
        val keyPrompt = prompt.trim()
        require(keyPrompt.length in 8..2_000) { "Describe the video in 8 to 2,000 characters." }
        require(resolution in setOf("256_16_9", "480_16_9")) {
            "AURA supports 256p or 480p 16:9 Cosmos output."
        }
        require(numFrames in 25..297) {
            "Cosmos video must contain between 25 and 297 frames at the selected resolution."
        }
        require(inferenceSteps in 1..100) { "Cosmos inference steps must be between 1 and 100." }
        require(guidanceScale in 1..7) { "Cosmos guidance scale must be between 1 and 7." }
        require(fps in 1..60) { "Cosmos frame rate must be between 1 and 60 FPS." }
        if (inputVideoBytes != null) {
            require(inputVideoBytes.isNotEmpty() && inputVideoBytes.size <= MAX_INPUT_VIDEO_BYTES) {
                "Choose an MP4 video no larger than 8 MB. Trim or compress longer clips first."
            }
            require(Mp4ContainerValidator.isValidMp4(inputVideoBytes)) {
                "The selected file is not a valid MP4 container. Choose or export a real .mp4 video."
            }
        }

        val isVideoEdit = inputVideoBytes != null
        val body = linkedMapOf<String, Any>(
            "model_mode" to if (isVideoEdit) "video2video" else "text2video",
            "prompt" to keyPrompt,
            "num_inference_steps" to inferenceSteps,
            "guidance_scale" to guidanceScale,
            "flow_shift" to 3,
            "fps" to fps,
            "resolution" to resolution,
            "num_frames" to numFrames
        )
        inputVideoBytes?.let { bytes ->
            body["input_reference"] = "data:video/mp4;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
        return body
    }

    private suspend fun generateVideoBytes(apiKey: String, body: Map<String, Any>): ByteArray {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Add a Cosmos-specific or main NVIDIA API key in Settings first." }
        val response = SafeHttpClient.postJsonFollowingTrustedRedirectsCancellable(
            endpoint = ENDPOINT,
            body = JSONObject(body).toString(),
            bearerToken = key,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = READ_TIMEOUT_MS,
            maxResponseBytes = MAX_RESPONSE_BODY_BYTES,
            maxRedirects = 3
        )
        if (response.status == 202) {
            // Cosmos 202 indicates an async video job. Poll the result URL (if provided in the
            // response body) for up to READ_TIMEOUT_MS, then fail closed with a clear message.
            val jobResultUrl = runCatching {
                val root = JSONObject(response.body)
                root.optString("job_result_url").takeIf { it.isNotBlank() }
                    ?: root.optString("result_url").takeIf { it.isNotBlank() }
            }.getOrNull()
            if (jobResultUrl != null) {
                return pollJobResult(jobResultUrl)
            }
            throw IOException(
                "Cosmos accepted an asynchronous video job without a result URL. " +
                "Retry once after a short delay; do not resubmit immediately."
            )
        }
        if (response.status !in 200..299) {
            val detail = runCatching {
                val root = JSONObject(response.body)
                root.optJSONObject("error")?.optString("message")?.ifBlank { root.optString("detail") }
                    ?: root.optString("detail")
            }.getOrDefault("")
            throw IOException(
                when (response.status) {
                    401, 403 -> "NVIDIA Cosmos rejected the saved API key."
                    404 -> "NVIDIA Cosmos3 Nano may not be provisioned for this API account/key. Confirm Public API Endpoint access in NVIDIA Build; a working /v1/models catalogue does not guarantee access to this model endpoint."
                    408, 504 -> "NVIDIA Cosmos video generation timed out. Try a shorter prompt."
                    413 -> "Cosmos rejected the source video or request size. Trim or compress the MP4 and try again."
                    422 -> detail.ifBlank { "Cosmos rejected the prompt or generation settings." }.take(260)
                    429 -> "NVIDIA Cosmos is rate-limited or temporarily busy."
                    else -> detail.ifBlank { "NVIDIA Cosmos returned HTTP " + response.status + "." }.take(260)
                }
            )
        }

        val json = runCatching { JSONObject(response.body) }
            .getOrElse { throw IOException("Cosmos returned invalid JSON instead of a video response.") }
        val encoded = json.optString("b64_video").trim()
        if (encoded.isBlank()) {
            val imageReturned = json.optString("b64_image").isNotBlank()
            throw IOException(
                if (imageReturned) {
                    "Cosmos returned an image, not an MP4 video. Check model_mode and endpoint deployment."
                } else {
                    "Cosmos returned no MP4 video. The endpoint may have returned an incomplete job."
                }
            )
        }
        val videoBytes = try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            throw IOException("Cosmos returned an invalid MP4 payload.")
        }
        if (videoBytes.isEmpty() || videoBytes.size > MAX_VIDEO_BYTES) {
            throw IOException("Cosmos returned a video outside AURA's 24 MB saved-video limit.")
        }
        if (!Mp4ContainerValidator.isValidMp4(videoBytes)) {
            throw IOException("Cosmos returned data that is not a valid MP4 container.")
        }
        return videoBytes
    }

    /** Poll a Cosmos async job result URL until it completes or the read timeout elapses. */
    private suspend fun pollJobResult(jobResultUrl: String): ByteArray {
        val deadline = System.currentTimeMillis() + READ_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val response = SafeHttpClient.postJsonFollowingTrustedRedirectsCancellable(
                endpoint = jobResultUrl,
                body = "{}",
                bearerToken = "",
                userAgent = USER_AGENT,
                connectTimeoutMs = 15_000,
                readTimeoutMs = 15_000,
                maxResponseBytes = MAX_RESPONSE_BODY_BYTES,
                maxRedirects = 3
            )
            if (response.status == 202) {
                delay(3_000)
                continue
            }
            if (response.status !in 200..299) {
                throw IOException("Cosmos job result returned HTTP ${response.status}.")
            }
            val json = runCatching { JSONObject(response.body) }
                .getOrElse { throw IOException("Cosmos job result returned invalid JSON.") }
            val encoded = json.optString("b64_video").trim()
            if (encoded.isBlank()) {
                delay(3_000)
                continue
            }
            val videoBytes = try {
                Base64.decode(encoded, Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                throw IOException("Cosmos job result returned an invalid MP4 payload.")
            }
            if (videoBytes.isEmpty() || videoBytes.size > MAX_VIDEO_BYTES) {
                throw IOException("Cosmos job result returned a video outside AURA's 24 MB saved-video limit.")
            }
            if (!Mp4ContainerValidator.isValidMp4(videoBytes)) {
                throw IOException("Cosmos job result returned data that is not a valid MP4 container.")
            }
            return videoBytes
        }
        throw IOException("Cosmos async video job did not complete within the timeout.")
    }

    private fun saveVideo(context: Context, bytes: ByteArray): String {
        val name = "aura_cosmos_${System.currentTimeMillis()}.mp4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AURA")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Android could not create the video file.")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IOException("Android could not write the video file.")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
            return "Movies/AURA/$name"
        }
        val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "AURA")
        if (!directory.exists() && !directory.mkdirs()) throw IOException("AURA could not create its video folder.")
        val file = File(directory, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }
}
