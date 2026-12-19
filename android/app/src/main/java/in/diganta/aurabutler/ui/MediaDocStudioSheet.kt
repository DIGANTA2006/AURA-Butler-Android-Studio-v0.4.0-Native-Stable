package `in`.diganta.aurabutler.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.diganta.aurabutler.data.MediaReasonerClient
import `in`.diganta.aurabutler.data.MediaReasonerProvider
import `in`.diganta.aurabutler.data.MediaReasonerRouting
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.data.NemotronPageElementsClient
import `in`.diganta.aurabutler.ui.glass.GlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max

private enum class DocVideoMode(val label: String) {
    DOC_LAYOUT("Document layout (Nemotron)"),
    VIDEO_MEDIA("Video & media reasoning")
}

/**
 * Combined Document Layout (NVIDIA nemotron-page-elements-v3) and Video/Media Reasoning
 * (NVIDIA Cosmos 3 Reasoner + Gemini Multimodal switch) studio using existing saved keys.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDocStudioSheet(
    visible: Boolean,
    nvidiaKey: String,
    geminiKey: String,
    cloudAllowed: Boolean,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val context = LocalContext.current
    val routingKeys = remember(context) { ModelRoutingKeyStore(context) }
    val pageElementsKey = ModelRoutingKeyStore.resolveKey(routingKeys.pageElementsApiKey, nvidiaKey)
    val cosmosKey = ModelRoutingKeyStore.resolveKey(routingKeys.cosmosApiKey, nvidiaKey)
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mode by remember { mutableStateOf(DocVideoMode.DOC_LAYOUT) }
    var provider by remember { mutableStateOf(MediaReasonerProvider.AUTO) }
    var extractTablesAfterScan by remember { mutableStateOf(true) }
    var prompt by remember { mutableStateOf("") }

    var mediaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var mediaMime by remember { mutableStateOf("") }
    var mediaLabel by remember { mutableStateOf("") }
    var imagePreview by remember { mutableStateOf<ImageBitmap?>(null) }

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { readCompressedDocImage(context, uri) }
            if (loaded == null) {
                status = "Could not read the selected document image."
            } else {
                mediaBytes = loaded.first
                mediaMime = loaded.second
                mediaLabel = "Document image (${loaded.first.size / 1024} KB)"
                imagePreview = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeByteArray(loaded.first, 0, loaded.first.size)?.asImageBitmap()
                }
                status = "$mediaLabel ready."
                resultText = ""
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { readMediaClip(context, uri) }
            if (loaded == null) {
                status = "Could not read that file, or it exceeds the 14 MB limit."
            } else {
                mediaBytes = loaded.first
                mediaMime = loaded.second
                val kb = loaded.first.size / 1024
                val kind = if (loaded.second.startsWith("video/")) "Video clip" else "Image"
                mediaLabel = "$kind (${loaded.second}, $kb KB)"
                imagePreview = if (loaded.second.startsWith("image/")) {
                    withContext(Dispatchers.IO) {
                        BitmapFactory.decodeByteArray(loaded.first, 0, loaded.first.size)?.asImageBitmap()
                    }
                } else {
                    null
                }
                status = "$mediaLabel ready."
                resultText = ""
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Doc & video studio", style = MaterialTheme.typography.titleLarge)

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocVideoMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = {
                            mode = option
                            status = ""
                            resultText = ""
                        },
                        label = { Text(option.label) }
                    )
                }
            }

            if (mode == DocVideoMode.DOC_LAYOUT) {
                Text(
                    "Uses your single NVIDIA key on nemotron-page-elements-v3 to detect tables, charts, titles, and layout regions, with optional vision transcription.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    "Pick a short video clip (under 14 MB) or image and switch between NVIDIA Cosmos 3 Reasoner and Gemini using your existing Settings keys.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (!cloudAllowed) {
                Text("Enable cloud AI and leave Device-only mode. Document layout uses the Page Elements key; video/media reasoning uses the Cosmos key or Gemini key. Private media is uploaded to the selected provider when you press Analyze.", style = MaterialTheme.typography.bodySmall)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        if (mode == DocVideoMode.DOC_LAYOUT) {
                            docPicker.launch("image/*")
                        } else {
                            mediaPicker.launch(arrayOf("video/*", "image/*"))
                        }
                    }
                ) {
                    Text(
                        when {
                            mediaBytes != null -> "Change file"
                            mode == DocVideoMode.DOC_LAYOUT -> "Pick document page"
                            else -> "Pick video or image"
                        }
                    )
                }
                if (mediaBytes != null) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            mediaBytes = null
                            mediaMime = ""
                            mediaLabel = ""
                            imagePreview = null
                            status = ""
                            resultText = ""
                        }
                    ) {
                        Text("Clear")
                    }
                }
            }

            if (mediaLabel.isNotBlank()) {
                Text(mediaLabel, style = MaterialTheme.typography.labelMedium)
            }

            imagePreview?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = "Selected page or image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                )
            }

            if (mode == DocVideoMode.DOC_LAYOUT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Extract detected tables & text", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = extractTablesAfterScan,
                        onCheckedChange = { extractTablesAfterScan = it },
                        enabled = !busy
                    )
                }
            }

            if (mode == DocVideoMode.VIDEO_MEDIA || extractTablesAfterScan) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaReasonerProvider.entries.forEach { option ->
                        FilterChip(
                            selected = provider == option,
                            onClick = { provider = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = {
                    Text(
                        if (mode == DocVideoMode.DOC_LAYOUT) "Optional question about tables/charts"
                        else "Ask a question about this video or image"
                    )
                },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            val selectedMediaProviderReady = when (provider) {
                MediaReasonerProvider.AUTO -> cosmosKey.isNotBlank() || geminiKey.isNotBlank()
                MediaReasonerProvider.NVIDIA_COSMOS -> cosmosKey.isNotBlank()
                MediaReasonerProvider.GEMINI -> geminiKey.isNotBlank()
            }
            val canRun = !busy && cloudAllowed && mediaBytes != null && when (mode) {
                DocVideoMode.DOC_LAYOUT -> mediaMime.startsWith("image/") && pageElementsKey.isNotBlank()
                DocVideoMode.VIDEO_MEDIA -> selectedMediaProviderReady
            }

            Button(
                enabled = canRun,
                onClick = {
                    val bytes = mediaBytes ?: return@Button
                    val mime = mediaMime
                    busy = true
                    resultText = ""
                    status = if (mode == DocVideoMode.DOC_LAYOUT) {
                        "Scanning layout with Nemotron Page Elements v3..."
                    } else {
                        "Analyzing with ${provider.label}..."
                    }
                    scope.launch {
                        val outcome = runCatching {
                            if (mode == DocVideoMode.DOC_LAYOUT) {
                                val layout = NemotronPageElementsClient.detect(
                                    nvidiaKey = pageElementsKey,
                                    imageBytes = bytes,
                                    mimeType = mime,
                                    endpoint = routingKeys.pageElementsEndpoint
                                )
                                val sb = StringBuilder()
                                sb.append("=== Nemotron Page Elements v3 ===\n")
                                sb.append(layout.summary)
                                val sec = String.format(Locale.US, "%.1f", layout.millis / 1000.0)
                                var finalStatus = "Layout detected in $sec s."
                                if (extractTablesAfterScan && (cosmosKey.isNotBlank() || geminiKey.isNotBlank())) {
                                    val extractPrompt = buildString {
                                        append("The page layout detector found: ")
                                        append(layout.countsByCategory.entries.joinToString(", ") { "${it.value} ${it.key}" }
                                            .ifBlank { "text blocks" })
                                        append(". Extract any tables as clean Markdown tables, summarize charts, and answer: ")
                                        append(prompt.trim().ifBlank { "Transcribe the key structured content accurately." })
                                    }
                                    val extracted = runCatching {
                                        MediaReasonerClient.analyze(
                                            mediaBytes = bytes,
                                            mimeType = mime,
                                            prompt = extractPrompt,
                                            nvidiaKey = cosmosKey,
                                            geminiKey = geminiKey,
                                            choice = provider
                                        )
                                    }
                                    extracted.onSuccess { res ->
                                        sb.append("\n\n=== Extracted Content (").append(res.modelUsed).append(") ===\n")
                                        sb.append(res.answer)
                                        val totalSec = String.format(Locale.US, "%.1f", (layout.millis + res.millis) / 1000.0)
                                        finalStatus = "Layout + extraction done in $totalSec s (${res.providerLabel})."
                                    }.onFailure { err ->
                                        sb.append("\n\n(Extraction skipped: ").append(err.message ?: "error").append(")")
                                    }
                                }
                                finalStatus to sb.toString()
                            } else {
                                val res = MediaReasonerClient.analyze(
                                    mediaBytes = bytes,
                                    mimeType = mime,
                                    prompt = prompt,
                                    nvidiaKey = cosmosKey,
                                    geminiKey = geminiKey,
                                    choice = provider
                                )
                                val sec = String.format(Locale.US, "%.1f", res.millis / 1000.0)
                                "Answered by ${res.providerLabel} (${res.modelUsed}) in $sec s." to res.answer
                            }
                        }
                        outcome.onSuccess { (msg, body) ->
                            status = msg
                            resultText = body
                        }.onFailure { err ->
                            status = err.message ?: "Analysis failed."
                        }
                        busy = false
                    }
                }
            ) {
                Text(
                    when {
                        busy -> "Working..."
                        mode == DocVideoMode.DOC_LAYOUT -> "Scan document layout"
                        else -> "Analyze media"
                    }
                )
            }

            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }

            if (resultText.isNotBlank()) {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        SelectionContainer {
                            Text(
                                text = resultText,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun readCompressedDocImage(context: Context, uri: Uri, maxDim: Int = 1536): Pair<ByteArray, String>? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDim * 2) {
        sample *= 2
    }
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null

    val longest = max(decoded.width, decoded.height)
    val scaled = if (longest > maxDim) {
        val scale = maxDim.toFloat() / longest.toFloat()
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(decoded, w, h, true).also { if (it !== decoded) decoded.recycle() }
    } else {
        decoded
    }

    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
    scaled.recycle()
    return out.toByteArray() to "image/jpeg"
}

private fun readMediaClip(context: Context, uri: Uri): Pair<ByteArray, String>? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty().ifBlank { "video/mp4" }
    if (mime.startsWith("image/")) {
        return readCompressedDocImage(context, uri)
    }
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16_384)
    var total = 0
    resolver.openInputStream(uri)?.use { input ->
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MediaReasonerRouting.MAX_INLINE_BYTES) return null
            out.write(buf, 0, n)
        }
    } ?: return null
    val bytes = out.toByteArray()
    if (bytes.isEmpty()) return null
    return bytes to mime
}