package `in`.diganta.aurabutler.image

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import `in`.diganta.aurabutler.data.SafeHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Text-to-video and video-to-video editing using the NVIDIA Cosmos3 Nano hosted endpoint. */
object NvidiaCosmosVideoClient {
    private const val ENDPOINT = `in`.diganta.aurabutler.data.ProviderEndpoints.NVIDIA_COSMOS3_NANO
    private const val USER_AGENT = "AURA-Butler-Android/0.21.0"
    // Cosmos returns base64 MP4 inside JSON; its response is larger than normal chat JSON.
    private const val MAX_RESPONSE_BYTES = SafeHttpClient.MAX_ALLOWED_MEDIA_RESPONSE_BYTES
    // Base64 expands source MP4 bytes; keep the upload within the shared HTTP request cap.
    private const val MAX_INPUT_VIDEO_BYTES = 8 * 1024 * 1024
    internal const val READ_TIMEOUT_MS = 300_000

    suspend fun generateAndSave(
        context: Context,
        apiKey: String,
        prompt: String,
        inputVideoBytes: ByteArray? = null
    ): String {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Add your NVIDIA API key in Settings first." }
        val cleanPrompt = prompt.trim()
        require(cleanPrompt.length in 8..2_000) { "Describe the video in 8 to 2,000 characters." }
        if (inputVideoBytes != null) {
            require(inputVideoBytes.isNotEmpty() && inputVideoBytes.size <= MAX_INPUT_VIDEO_BYTES) {
                "Choose an MP4 video no larger than 8 MB. Trim or compress longer clips first."
            }
            require(Mp4ContainerValidator.isValidMp4(inputVideoBytes)) {
                "The selected file is not a valid MP4 container. Choose or export a real .mp4 video."
            }
        }

        val isVideoEdit = inputVideoBytes != null
        val body = JSONObject()
            .put("model_mode", if (isVideoEdit) "video2video" else "text2video")
            .put("prompt", cleanPrompt)
            .put("num_inference_steps", 35)
            .put("guidance_scale", 6)
            .put("flow_shift", 3)
            .put("fps", 24)
            .put("resolution", "480_16_9")
            .put("num_frames", 121)
        inputVideoBytes?.let { bytes ->
            body.put("input_reference", "data:video/mp4;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}")
        }
        val response = SafeHttpClient.postJsonFollowingTrustedRedirectsCancellable(
            endpoint = ENDPOINT,
            body = body.toString(),
            bearerToken = key,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = READ_TIMEOUT_MS,
            maxResponseBytes = MAX_RESPONSE_BYTES,
            maxRedirects = 3
        )
        if (response.status == 202) {
            throw IOException("Cosmos accepted an asynchronous video job, but this AURA build does not have a verified job-result polling contract. Do not submit again immediately; that could create a duplicate job or charge.")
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
                    else -> detail.ifBlank { "NVIDIA Cosmos returned HTTP ${response.status}." }.take(260)
                }
            )
        }

        val encoded = runCatching { JSONObject(response.body).optString("b64_video") }
            .getOrDefault("")
        if (encoded.isBlank()) throw IOException("Cosmos returned no MP4 video. The endpoint may have returned an image or an incomplete job.")
        val videoBytes = try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            throw IOException("Cosmos returned an invalid MP4 payload.")
        }
        if (videoBytes.isEmpty() || videoBytes.size > MAX_RESPONSE_BYTES) {
            throw IOException("Cosmos returned a video outside AURA's size limit.")
        }
        return saveVideo(context.applicationContext, videoBytes)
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
