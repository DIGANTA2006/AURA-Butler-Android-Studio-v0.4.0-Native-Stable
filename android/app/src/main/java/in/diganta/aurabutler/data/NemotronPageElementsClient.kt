package `in`.diganta.aurabutler.data

import android.util.Base64
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import `in`.diganta.aurabutler.runtime.SecretRedactor
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

data class PageBoundingBox(
    val xMin: Double,
    val yMin: Double,
    val xMax: Double,
    val yMax: Double,
    val confidence: Double
)

data class PageElement(
    val category: String,
    val box: PageBoundingBox
)

data class PageElementsResult(
    val elements: List<PageElement>,
    val countsByCategory: Map<String, Int>,
    val summary: String,
    val millis: Long = 0L
)

/**
 * Document layout detector backed by NVIDIA's hosted nemotron-page-elements-v3 endpoint
 * using the single saved NVIDIA API key. Parsing uses pure Kotlin so JVM unit tests run
 * without Android org.json stubs.
 */
object NemotronPageElementsClient {
    const val ENDPOINT = "https://ai.api.nvidia.com/v1/cv/nvidia/nemotron-page-elements-v3"
    private const val USER_AGENT = "AURA-Butler-Android/0.22.0"
    private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
    private const val MAX_INLINE_BASE64_CHARS = 262_000 // ~195 KB binary; NVIDIA's hosted limit is ~1 MB base64
    private const val MIN_CONFIDENCE = 0.25

    suspend fun detect(
        nvidiaKey: String,
        imageBytes: ByteArray,
        mimeType: String,
        endpoint: String = ENDPOINT
    ): PageElementsResult = withContext(Dispatchers.IO) {
        val cleanKey = nvidiaKey.trim()
        require(cleanKey.isNotBlank()) { "Add your NVIDIA API key in Settings first." }
        require(imageBytes.isNotEmpty()) { "Pick a document page photo first." }

        val started = System.currentTimeMillis()
        val normMime = when (mimeType.lowercase(Locale.US)) {
            "image/png", "image/jpeg", "image/webp" -> mimeType.lowercase(Locale.US)
            else -> "image/jpeg"
        }
        val (uploadBytes, uploadMime) = prepareUploadImage(imageBytes, normMime)
        val b64 = Base64.encodeToString(uploadBytes, Base64.NO_WRAP)
        if (b64.length >= MAX_INLINE_BASE64_CHARS) {
            throw IOException("The selected document image is too large for NVIDIA's hosted input limit. Crop the page and retry.")
        }
        val payload = """{"input":[{"type":"image_url","url":"data:$uploadMime;base64,$b64"}]}"""

        val targetUrl = endpoint.trim().ifBlank { ENDPOINT }
        // SafeHttpClient enforces HTTPS, bounds request/response sizes, and only follows trusted redirects.
        val response = SafeHttpClient.postJsonFollowingTrustedRedirectsCancellable(
            endpoint = targetUrl,
            body = payload,
            bearerToken = cleanKey,
            userAgent = USER_AGENT,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 90_000,
            maxResponseBytes = MAX_RESPONSE_BYTES,
            maxRedirects = 3
        )
        val status = response.status
        val respBody = response.body
        if (status !in 200..299) {
            val detail = SecretRedactor.redact(respBody.replace(Regex("\\s+"), " ").take(200), 200)
            throw IOException("Nemotron Page Elements v3 returned HTTP $status. ${detail.ifBlank { "Check the key and configured endpoint." }}")
        }
        parseDetections(respBody).copy(millis = System.currentTimeMillis() - started)
    }

    /**
     * Keeps the hosted inline image data URI below NVIDIA's documented input limit.
     * Large phone photos are resized/re-encoded in memory; the original file is never modified.
     */
    private fun prepareUploadImage(bytes: ByteArray, mimeType: String): Pair<ByteArray, String> {
        if (Base64.encodeToString(bytes, Base64.NO_WRAP).length < MAX_INLINE_BASE64_CHARS) {
            return bytes to mimeType
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Page Elements could not decode the selected image.")
        }
        var sample = 1
        while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtMost(16) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IOException("Page Elements could not decode the selected image.")
        try {
            for (edge in intArrayOf(1600, 1400, 1200, 1000, 800, 640)) {
                val scale = minOf(1.0, edge.toDouble() / maxOf(decoded.width, decoded.height))
                val width = maxOf(1, (decoded.width * scale).toInt())
                val height = maxOf(1, (decoded.height * scale).toInt())
                val bitmap = if (width == decoded.width && height == decoded.height) decoded
                    else Bitmap.createScaledBitmap(decoded, width, height, true)
                try {
                    for (quality in intArrayOf(88, 80, 72, 64, 56, 48)) {
                        val output = ByteArrayOutputStream()
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) continue
                        val candidate = output.toByteArray()
                        val estimate = ((candidate.size + 2) / 3) * 4
                        if (estimate < MAX_INLINE_BASE64_CHARS) return candidate to "image/jpeg"
                    }
                } finally {
                    if (bitmap !== decoded) bitmap.recycle()
                }
            }
        } finally {
            decoded.recycle()
        }
        throw IOException("This page is too detailed for the hosted input limit. Crop it into smaller sections and retry.")
    }

    /** Pure Kotlin parser for NVIDIA nemotron-page-elements-v3 JSON payloads. */
    fun parseDetections(jsonBody: String, minConfidence: Double = MIN_CONFIDENCE): PageElementsResult {
        val root = runCatching { MiniJson.parse(jsonBody) }.getOrNull() as? Map<*, *>
            ?: return PageElementsResult(
                elements = emptyList(),
                countsByCategory = emptyMap(),
                summary = "No structured page elements could be parsed from the response."
            )

        val elements = mutableListOf<PageElement>()
        val dataList = root["data"] as? List<*> ?: emptyList<Any?>()
        for (entry in dataList) {
            val obj = entry as? Map<*, *> ?: continue
            val boxesObj = obj["bounding_boxes"]
            when (boxesObj) {
                is Map<*, *> -> {
                    for ((rawCategory, rawBoxes) in boxesObj) {
                        val category = rawCategory?.toString()?.trim().orEmpty().ifBlank { "element" }
                        val list = rawBoxes as? List<*> ?: continue
                        for (item in list) {
                            val b = parseBox(item as? Map<*, *>) ?: continue
                            if (b.confidence >= minConfidence) {
                                elements += PageElement(category = category, box = b)
                            }
                        }
                    }
                }
                is List<*> -> {
                    for (item in boxesObj) {
                        val map = item as? Map<*, *> ?: continue
                        val category = (map["label"] ?: map["class"] ?: map["type"] ?: "element")
                            .toString().trim().ifBlank { "element" }
                        val b = parseBox(map) ?: continue
                        if (b.confidence >= minConfidence) {
                            elements += PageElement(category = category, box = b)
                        }
                    }
                }
            }
        }

        val sorted = elements.sortedWith(compareBy<PageElement> { it.box.yMin }.thenBy { it.box.xMin })
        val counts = linkedMapOf<String, Int>()
        for (el in sorted) {
            counts[el.category] = (counts[el.category] ?: 0) + 1
        }
        val summary = formatSummary(sorted, counts)
        return PageElementsResult(
            elements = sorted,
            countsByCategory = counts,
            summary = summary
        )
    }

    private fun parseBox(map: Map<*, *>?): PageBoundingBox? {
        if (map == null) return null
        val xMin = num(map["x_min"] ?: map["xmin"]) ?: return null
        val yMin = num(map["y_min"] ?: map["ymin"]) ?: return null
        val xMax = num(map["x_max"] ?: map["xmax"]) ?: return null
        val yMax = num(map["y_max"] ?: map["ymax"]) ?: return null
        val conf = num(map["confidence"] ?: map["score"]) ?: 1.0
        return PageBoundingBox(xMin = xMin, yMin = yMin, xMax = xMax, yMax = yMax, confidence = conf)
    }

    private fun num(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull()
        else -> null
    }

    private fun formatSummary(elements: List<PageElement>, counts: Map<String, Int>): String {
        if (elements.isEmpty()) {
            return "No tables, charts, titles, or layout blocks were detected on this page."
        }
        val sb = StringBuilder()
        sb.append("Detected ").append(elements.size).append(" page element")
        if (elements.size != 1) sb.append('s')
        sb.append(": ")
        sb.append(counts.entries.joinToString(", ") { (k, v) -> "$v $k" })
        sb.append("\n\nReading order (top to bottom):")
        elements.take(25).forEachIndexed { idx, el ->
            val pct = String.format(Locale.US, "%.0f%%", el.box.confidence * 100.0)
            val region = String.format(
                Locale.US,
                "[x:%.2f..%.2f, y:%.2f..%.2f]",
                el.box.xMin, el.box.xMax, el.box.yMin, el.box.yMax
            )
            sb.append("\n").append(idx + 1).append(". ")
                .append(el.category).append(" (").append(pct).append(") ").append(region)
        }
        return sb.toString()
    }



    private object MiniJson {
        fun parse(text: String): Any? = Parser(text).parseValue()

        private class Parser(private val s: String) {
            private var i = 0

            fun parseValue(): Any? {
                skipWs()
                if (i >= s.length) return null
                return when (s[i]) {
                    '{' -> parseObject()
                    '[' -> parseArray()
                    '"' -> parseString()
                    't' -> { i += 4; true }
                    'f' -> { i += 5; false }
                    'n' -> { i += 4; null }
                    else -> parseNumber()
                }
            }

            private fun parseObject(): Map<String, Any?> {
                i++ // '{'
                val map = linkedMapOf<String, Any?>()
                skipWs()
                if (i < s.length && s[i] == '}') { i++; return map }
                while (i < s.length) {
                    skipWs()
                    val key = parseString()
                    skipWs()
                    if (i < s.length && s[i] == ':') i++
                    map[key] = parseValue()
                    skipWs()
                    if (i < s.length && s[i] == ',') {
                        i++
                    } else if (i < s.length && s[i] == '}') {
                        i++; break
                    } else {
                        break
                    }
                }
                return map
            }

            private fun parseArray(): List<Any?> {
                i++ // '['
                val list = mutableListOf<Any?>()
                skipWs()
                if (i < s.length && s[i] == ']') { i++; return list }
                while (i < s.length) {
                    list += parseValue()
                    skipWs()
                    if (i < s.length && s[i] == ',') {
                        i++
                    } else if (i < s.length && s[i] == ']') {
                        i++; break
                    } else {
                        break
                    }
                }
                return list
            }

            private fun parseString(): String {
                if (i >= s.length || s[i] != '"') return ""
                i++ // opening '"'
                val sb = StringBuilder()
                while (i < s.length) {
                    val c = s[i++]
                    if (c == '"') break
                    if (c == '\\' && i < s.length) {
                        when (val esc = s[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (i + 4 <= s.length) {
                                val code = s.substring(i, i + 4).toIntOrNull(16)
                                if (code != null) sb.append(code.toChar())
                                i += 4
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(c)
                    }
                }
                return sb.toString()
            }

            private fun parseNumber(): Double {
                val start = i
                while (i < s.length && s[i] in "-+0123456789.eE") i++
                return s.substring(start, i).toDoubleOrNull() ?: 0.0
            }

            private fun skipWs() {
                while (i < s.length && s[i] <= ' ') i++
            }
        }
    }
}