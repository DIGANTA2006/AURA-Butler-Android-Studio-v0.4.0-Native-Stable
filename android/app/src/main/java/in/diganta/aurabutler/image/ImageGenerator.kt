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
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import `in`.diganta.aurabutler.runtime.LocalEndpointClassifier
import java.net.URLEncoder

data class ImageRequest(
    val prompt: String,
    val width: Int,
    val height: Int,
    val steps: Int,
    val seed: Long?
)

class ImageEditRequest(
    val prompt: String,
    val sourceBytes: ByteArray,
    val sourceMime: String,
    val width: Int,
    val height: Int
)

data class GeneratedImage(
    val bytes: ByteArray,
    val providerLabel: String,
    val millis: Long,
    val savedTo: String
)

/**
- Makes or edits an image with the chosen provider and saves it to Pictures/Butler.
- Qwen Image Edit, Gemini, and OpenAI use your own accounts and keys.
 */
object ImageGenerator {
    private const val USER_AGENT = "AURA-Butler-Android/0.20.0"
    internal const val MAX_RESPONSE_BYTES = SafeHttpClient.MAX_ALLOWED_RESPONSE_BYTES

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
            openAiReady = settings.openAiKey.isNotBlank()
        )
        var selectedProvider: ImageProvider? = null
        var generatedBytes: ByteArray? = null
        val failures = mutableListOf<String>()
        for (candidate in candidates) {
            try {
                generatedBytes = when (candidate) {
                    ImageProvider.NVIDIA -> NvidiaImageClient.generate(nvidiaKey, request)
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
        val bytes = validateImageBytes(generatedBytes ?: throw IOException(
            "All automatic image providers failed. " + failures.joinToString(" | ").take(700)
        ))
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

    suspend fun edit(
        context: Context,
        settings: ImageSettings,
        geminiKey: String,
        routingKeys: `in`.diganta.aurabutler.data.ModelRoutingKeyStore,
        request: ImageEditRequest,
        choice: ImageEditProvider
    ): GeneratedImage = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val editedBytes = validateImageBytes(when (choice) {
            ImageEditProvider.GEMINI -> editWithGemini(geminiKey, request)
            ImageEditProvider.QWEN -> editWithQwen(routingKeys, request)
            ImageEditProvider.OPENAI -> editWithOpenAi(settings, request)
        })
        val mime = ImageRouting.mimeFor(editedBytes)
        val name = "aura_edit_${System.currentTimeMillis()}.${ImageRouting.extensionFor(mime)}"
        GeneratedImage(
            bytes = editedBytes,
            providerLabel = choice.label,
            millis = System.currentTimeMillis() - started,
            savedTo = saveToPictures(context, name, mime, editedBytes)
        )
    }

    private fun editWithGemini(geminiKey: String, request: ImageEditRequest): ByteArray {
        val cleanKey = geminiKey.trim()
        require(cleanKey.isNotBlank()) { "Add your Gemini API key in Settings first." }
        val b64 = Base64.encodeToString(request.sourceBytes, Base64.NO_WRAP)
        val parts = JSONArray()
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", request.sourceMime)
                        .put("data", b64)
                )
            )
            .put(JSONObject().put("text", request.prompt))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            )
            .toString()

        val models = listOf("gemini-nano-banana-2.1", "gemini-3.1-flash-image", "gemini-2.5-flash-image")
        var lastError = "Gemini image editing failed."
        for (model in models) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val (status, respBody) = postJsonRaw(
                endpoint = endpoint,
                body = body,
                headers = mapOf("x-goog-api-key" to cleanKey)
            )
            if (status in 200..299) {
                val json = JSONObject(respBody)
                val candidates = json.optJSONArray("candidates")
                val textNotes = mutableListOf<String>()
                if (candidates != null) {
                    for (i in 0 until candidates.length()) {
                        val respParts = candidates.optJSONObject(i)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts") ?: continue
                        for (j in 0 until respParts.length()) {
                            val part = respParts.optJSONObject(j) ?: continue
                            val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                            val encoded = inline?.optString("data").orEmpty()
                            if (encoded.isNotBlank()) {
                                return Base64.decode(encoded, Base64.DEFAULT)
                            }
                            val text = part.optString("text").trim()
                            if (text.isNotBlank()) textNotes += text
                        }
                    }
                }
                val note = textNotes.joinToString(" ").take(200)
                throw IOException(
                    if (note.isNotBlank()) "Gemini returned text instead of an image: $note"
                    else "Gemini returned no edited image. Try phrasing the edit more explicitly."
                )
            }
            val apiMsg = runCatching {
                JSONObject(respBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            lastError = "Gemini ($model) returned HTTP $status" +
                if (apiMsg.isNotBlank()) ": ${apiMsg.take(180)}" else "."
            val tryNext = status == 404 || (status == 400 && apiMsg.contains("not found", ignoreCase = true))
            if (!tryNext) throw IOException(lastError)
        }
        throw IOException(lastError)
    }

    private fun editWithQwen(routingKeys: `in`.diganta.aurabutler.data.ModelRoutingKeyStore, request: ImageEditRequest): ByteArray {
        val apiKey = routingKeys.qwenEditApiKey.trim()
        require(apiKey.isNotBlank()) { "Add your Qwen Image Edit API key in Setup first." }
        val endpoint = routingKeys.qwenEditEndpoint.trim().ifBlank { `in`.diganta.aurabutler.image.ImageSettings.DEFAULT_QWEN_EDIT_ENDPOINT }
        require(endpoint.startsWith("https://")) { "The Qwen Edit endpoint URL must start with https://." }

        if (endpoint.trimEnd('/').endsWith("/images/edits")) {
            return postMultipartImageEdit(
                endpoint = endpoint,
                bearerToken = apiKey,
                model = "qwen/qwen-image-edit",
                request = request,
                providerName = "Qwen Edit endpoint"
            )
        }

        val b64 = Base64.encodeToString(request.sourceBytes, Base64.NO_WRAP)
        val dataUri = "data:${request.sourceMime};base64,$b64"
        val content = JSONArray()
            .put(JSONObject().put("image", dataUri))
            .put(JSONObject().put("text", request.prompt))
        val message = JSONObject()
            .put("role", "user")
            .put("content", content)
        val body = JSONObject()
            .put("model", "qwen-image-2.0")
            .put("input", JSONObject().put("messages", JSONArray().put(message)))
            .put("parameters", JSONObject().put("n", 1).put("watermark", false))
            .toString()

        val (status, respBody) = postJsonRaw(
            endpoint = endpoint,
            body = body,
            headers = mapOf("Authorization" to "Bearer $apiKey")
        )
        if (status !in 200..299) {
            val apiMsg = runCatching {
                val err = JSONObject(respBody)
                err.optString("message").ifBlank { err.optJSONObject("error")?.optString("message").orEmpty() }
            }.getOrDefault("")
            throw IOException(
                "Qwen Image Edit returned HTTP $status" +
                    if (apiMsg.isNotBlank()) ": ${apiMsg.take(200)}" else ". Check your Qwen API key and endpoint URL."
            )
        }

        val json = JSONObject(respBody)
        val choices = json.optJSONObject("output")?.optJSONArray("choices")
        if (choices != null) {
            for (i in 0 until choices.length()) {
                val items = choices.optJSONObject(i)
                    ?.optJSONObject("message")
                    ?.optJSONArray("content") ?: continue
                for (j in 0 until items.length()) {
                    val imgVal = items.optJSONObject(j)?.optString("image").orEmpty()
                    if (imgVal.isNotBlank()) return decodeOrDownloadImage(imgVal)
                }
            }
        }
        val data0 = json.optJSONArray("data")?.optJSONObject(0)
        if (data0 != null) {
            val encoded = data0.optString("b64_json")
            if (encoded.isNotBlank()) return Base64.decode(encoded, Base64.DEFAULT)
            val url = data0.optString("url")
            if (url.isNotBlank()) return downloadImageUrl(url)
        }
        throw IOException("Qwen Image Edit returned no image.")
    }

    private fun editWithOpenAi(settings: ImageSettings, request: ImageEditRequest): ByteArray {
        require(settings.openAiKey.isNotBlank()) { "Add your OpenAI API key in Setup first." }
        return postMultipartImageEdit(
            endpoint = "https://api.openai.com/v1/images/edits",
            bearerToken = settings.openAiKey.trim(),
            model = "gpt-image-1",
            request = request,
            providerName = "OpenAI"
        )
    }

    private fun postJsonRaw(
        endpoint: String,
        body: String,
        headers: Map<String, String>
    ): Pair<Int, String> {
        val uri = runCatching { URI(endpoint.trim()) }.getOrElse { throw IOException("Image provider endpoint is invalid.") }
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
            uri.userInfo.isNullOrBlank() && uri.fragment == null) {
            "Image provider endpoints must use HTTPS and must not embed credentials."
        }
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        require(bodyBytes.size <= 16 * 1024 * 1024) { "Image edit request exceeds AURA's upload limit." }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            connection.outputStream.use { it.write(bodyBytes) }
            val status = connection.responseCode
            if (status in 300..399) throw IOException("The image provider attempted an untrusted redirect; no credentials were forwarded.")
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = if (stream != null) stream.use { readLimited(it) } else ByteArray(0)
            status to String(bytes, Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    private fun postMultipartImageEdit(
        endpoint: String,
        bearerToken: String,
        model: String,
        request: ImageEditRequest,
        providerName: String
    ): ByteArray {
        val uri = runCatching { URI(endpoint.trim()) }.getOrElse { throw IOException("Image edit endpoint is invalid.") }
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
            uri.userInfo.isNullOrBlank() && uri.fragment == null) {
            "Image edit endpoints must use HTTPS and must not embed credentials."
        }
        require(request.sourceBytes.isNotEmpty() && request.sourceBytes.size <= 12 * 1024 * 1024) {
            "The selected photo exceeds AURA's 12 MB edit upload limit. Choose a smaller image."
        }
        val boundary = "----AuraEditBoundary${System.currentTimeMillis()}"
        val ext = ImageRouting.extensionFor(request.sourceMime)
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        val (status, respBody) = try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("Authorization", "Bearer $bearerToken")
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.outputStream.use { out ->
                fun writeTextPart(name: String, value: String) {
                    val part = "--$boundary\r\n" +
                        "Content-Disposition: form-data; name=\"$name\"\r\n\r\n" +
                        "$value\r\n"
                    out.write(part.toByteArray(Charsets.UTF_8))
                }
                writeTextPart("model", model)
                writeTextPart("prompt", request.prompt)
                writeTextPart("n", "1")
                val fileHeader = "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"image\"; filename=\"input.$ext\"\r\n" +
                    "Content-Type: ${request.sourceMime}\r\n\r\n"
                out.write(fileHeader.toByteArray(Charsets.UTF_8))
                out.write(request.sourceBytes)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            if (code in 300..399) throw IOException("The image editor attempted an untrusted redirect; no credentials were forwarded.")
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = if (stream != null) stream.use { readLimited(it) } else ByteArray(0)
            code to String(bytes, Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }

        if (status !in 200..299) {
            val apiMsg = runCatching {
                JSONObject(respBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            throw IOException(
                "$providerName returned HTTP $status" +
                    if (apiMsg.isNotBlank()) ": ${apiMsg.take(200)}" else ". Check your key and endpoint."
            )
        }
        val data0 = JSONObject(respBody).optJSONArray("data")?.optJSONObject(0)
        val encoded = data0?.optString("b64_json").orEmpty()
        if (encoded.isNotBlank()) return Base64.decode(encoded, Base64.DEFAULT)
        val url = data0?.optString("url").orEmpty()
        if (url.isNotBlank()) return downloadImageUrl(url)
        throw IOException("$providerName returned no edited image.")
    }

    private fun decodeOrDownloadImage(value: String): ByteArray {
        val trimmed = value.trim()
        return when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> downloadImageUrl(trimmed)
            trimmed.startsWith("data:image/") -> {
                val comma = trimmed.indexOf(',')
                if (comma < 0) throw IOException("Malformed base64 image response.")
                validateImageBytes(Base64.decode(trimmed.substring(comma + 1), Base64.DEFAULT))
            }
            else -> validateImageBytes(Base64.decode(trimmed, Base64.DEFAULT))
        }
    }

    private fun downloadImageUrl(url: String): ByteArray {
        val uri = runCatching { URI(url.trim()) }.getOrElse { throw IOException("The image provider returned an invalid image URL.") }
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
            uri.userInfo.isNullOrBlank() && uri.fragment == null &&
            !LocalEndpointClassifier.isLocalEndpoint(uri.toString())) {
            "The image provider returned an unsafe image URL. Only public HTTPS image URLs are accepted."
        }
        val connection = URL(uri.toString()).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 90_000
            connection.setRequestProperty("Accept", "image/*")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val status = connection.responseCode
            if (status in 300..399) throw IOException("The image download attempted an untrusted redirect.")
            if (status !in 200..299) {
                throw IOException("Downloading the edited image returned HTTP $status.")
            }
            val responseType = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
            if (responseType.isNotBlank() && !responseType.startsWith("image/") && responseType != "application/octet-stream") {
                throw IOException("The image provider URL did not return an image content type.")
            }
            connection.inputStream.use { readLimited(it) }
        } finally {
            connection.disconnect()
        }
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
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 90_000
            connection.setRequestProperty("Accept", "image/*")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val status = connection.responseCode
            if (status in 300..399) throw IOException("The free image service attempted an untrusted redirect.")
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

    private fun validateImageBytes(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty() || bytes.size > MAX_RESPONSE_BYTES) throw IOException("Image provider returned an empty or oversized image.")
        val isJpeg = bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
        val isPng = bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4e.toByte() && bytes[3] == 0x47.toByte() && bytes[4] == 0x0d.toByte() &&
            bytes[5] == 0x0a.toByte() && bytes[6] == 0x1a.toByte() && bytes[7] == 0x0a.toByte()
        val isWebp = bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        if (!isJpeg && !isPng && !isWebp) throw IOException("Image provider returned an unrecognized image format.")
        return bytes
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