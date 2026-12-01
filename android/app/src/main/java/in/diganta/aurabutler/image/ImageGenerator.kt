package `in`.diganta.aurabutler.image

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import `in`.diganta.aurabutler.data.SafeHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ImageRequest(
    val prompt: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val seed: Long?
)

data class GeneratedImage(
    val bytes: ByteArray,
    val providerLabel: String,
    val millis: Long,
    val savedTo: String
)

/**
 * Makes an image with the chosen provider and saves it to Pictures/Butler.
 * Modal GPU and OpenAI use your own accounts and keys. Images on those paths are not
 * counted against AURA's shared daily cloud budget.
 */
object ImageGenerator {
    private const val USER_AGENT = "AURA-Butler-Android/0.20.0"
    private const val MAX_RESPONSE_BYTES = 12 * 1024 * 1024

    suspend fun generate(
        context: Context,
        settings: ImageSettings,
        nvidiaKey: String,
        request: ImageRequest,
        choice: ImageProvider
    ): GeneratedImage = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val candidates = ImageRouting.providerCandidates(
            choice = choice,
            nvidiaReady = nvidiaKey.isNotBlank(),
            modalReady = settings.modalEndpoint.isNotBlank() && settings.modalToken.isNotBlank(),
            openAiReady = settings.openAiKey.isNotBlank()
        )
        var selectedProvider: ImageProvider? = null
        var generatedBytes: ByteArray? = null
        val failures = mutableListOf<String>()
        for (candidate in candidates) {
            try {
                generatedBytes = when (candidate) {
                    ImageProvider.NVIDIA -> NvidiaImageClient.generate(nvidiaKey, request)
                    ImageProvider.MODAL_GPU -> generateOnModal(settings, request)
                    ImageProvider.OPENAI -> generateWithOpenAi(settings, request)
                    ImageProvider.AUTO, ImageProvider.FREE -> generateFree(request)
                }
                selectedProvider = candidate
                break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (choice != ImageProvider.AUTO) throw error
                failures += "${candidate.label}: ${(error.message ?: error.javaClass.simpleName).take(160)}"
            }
        }
        val bytes = generatedBytes ?: throw IOException(
            "All automatic image providers failed. " + failures.joinToString(" | ").take(700)
        )
        val provider = selectedProvider ?: ImageProvider.FREE
        val mime = ImageRouting.mimeFor(bytes)
        val name = "aura_${System.currentTimeMillis()}.${ImageRouting.extensionFor(mime)}"
        GeneratedImage(
            bytes = bytes,
            providerLabel = provider.label,
            millis = System.currentTimeMillis() - started,
            savedTo = saveToPictures(context, name, mime, bytes)
        )
    }

    private fun generateOnModal(settings: ImageSettings, request: ImageRequest): ByteArray {
        val endpoint = settings.modalEndpoint.trim()
        require(endpoint.startsWith("https://")) { "The Modal image URL must start with https://." }
        require(settings.modalToken.isNotBlank()) { "Add the Modal image token in the setup section first." }

        val body = JSONObject()
            .put("token", settings.modalToken)
            .put("prompt", request.prompt)
            .put("width", request.width)
            .put("height", request.height)
            .put("steps", request.steps)
        request.seed?.let { body.put("seed", it) }

        val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
            endpoint = endpoint,
            body = body.toString(),
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 120_000,
            maxResponseBytes = MAX_RESPONSE_BYTES,
            maxRedirects = 3
        )
        if (response.status !in 200..299) {
            throw IOException("The Modal image server returned HTTP ${response.status}.")
        }
        val json = JSONObject(response.body)
        val serverError = json.optString("error")
        if (serverError.isNotBlank()) throw IOException(serverError.take(200))
        val encoded = json.optString("image_base64")
        if (encoded.isBlank()) throw IOException("The Modal image server returned no image.")
        return Base64.decode(encoded, Base64.DEFAULT)
    }

    private fun generateWithOpenAi(settings: ImageSettings, request: ImageRequest): ByteArray {
        require(settings.openAiKey.isNotBlank()) { "Add your OpenAI API key in the setup section first." }
        val size = when {
            request.width > request.height -> "1536x1024"
            request.width < request.height -> "1024x1536"
            else -> "1024x1024"
        }
        val body = JSONObject()
            .put("model", "gpt-image-1")
            .put("prompt", request.prompt)
            .put("size", size)
            .put("quality", "low")
            .put("n", 1)
        val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
            endpoint = "https://api.openai.com/v1/images/generations",
            body = body.toString(),
            bearerToken = settings.openAiKey,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 120_000,
            maxResponseBytes = MAX_RESPONSE_BYTES,
            maxRedirects = 3
        )
        if (response.status !in 200..299) {
            throw IOException("OpenAI returned HTTP ${response.status}. Check the key and billing.")
        }
        val encoded = JSONObject(response.body)
            .optJSONArray("data")
            ?.optJSONObject(0)
            ?.optString("b64_json")
            .orEmpty()
        if (encoded.isBlank()) throw IOException("OpenAI returned no image.")
        return Base64.decode(encoded, Base64.DEFAULT)
    }

    /** Keyless fallback. Quality and availability depend on the free service. */
    private fun generateFree(request: ImageRequest): ByteArray {
        val seed = request.seed ?: (System.currentTimeMillis() % 100_000L)
        val prompt = URLEncoder.encode(request.prompt, "UTF-8").replace("+", "%20")
        val url = "https://image.pollinations.ai/prompt/$prompt" +
            "?width=${request.width}&height=${request.height}&nologo=true&seed=$seed"
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 90_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException("The free image service returned HTTP $status. Try another provider.")
            }
            if (!connection.contentType.orEmpty().startsWith("image/")) {
                throw IOException("The free image service did not return an image. Try another provider.")
            }
            connection.inputStream.use { input -> readLimited(input) }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RESPONSE_BYTES) throw IOException("The image is too large to save.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun saveToPictures(context: Context, name: String, mime: String, bytes: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Butler")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("could not create the image file")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IOException("could not write the image file")
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return "Pictures/Butler"
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Butler").apply { mkdirs() }
        val file = File(dir, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }
}