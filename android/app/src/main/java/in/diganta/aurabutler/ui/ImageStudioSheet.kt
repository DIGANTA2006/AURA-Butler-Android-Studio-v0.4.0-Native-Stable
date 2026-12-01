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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import `in`.diganta.aurabutler.image.GeneratedImage
import `in`.diganta.aurabutler.image.ImageAspect
import `in`.diganta.aurabutler.image.ImageEditProvider
import `in`.diganta.aurabutler.image.ImageEditRequest
import `in`.diganta.aurabutler.image.ImageGenerator
import `in`.diganta.aurabutler.image.ImageProvider
import `in`.diganta.aurabutler.image.ImageRequest
import `in`.diganta.aurabutler.image.ImageRouting
import `in`.diganta.aurabutler.image.ImageSettings
import `in`.diganta.aurabutler.image.ImageStudioMode
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Image studio: switch between text-to-image generation and photo editing across your configured providers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageStudioSheet(
    visible: Boolean,
    nvidiaKey: String,
    geminiKey: String = "",
    cloudAllowed: Boolean,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ImageSettings(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mode by remember { mutableStateOf(ImageStudioMode.GENERATE) }
    var prompt by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf(ImageAspect.SQUARE_512) }
    var provider by remember { mutableStateOf(settings.provider) }
    var editProvider by remember { mutableStateOf(settings.editProvider) }

    var sourceBytes by remember { mutableStateOf<ByteArray?>(null) }
    var sourceMime by remember { mutableStateOf("image/jpeg") }
    var sourcePreview by remember { mutableStateOf<ImageBitmap?>(null) }

    var showSetup by remember { mutableStateOf(false) }
    var qwenKey by remember { mutableStateOf(settings.qwenEditKey) }
    var qwenUrl by remember { mutableStateOf(settings.qwenEditEndpoint) }
    var modalUrl by remember { mutableStateOf(settings.modalEndpoint) }
    var modalToken by remember { mutableStateOf(settings.modalToken) }
    var openAiKey by remember { mutableStateOf(settings.openAiKey) }

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { loadCompressedImage(context, uri) }
            if (loaded == null) {
                status = "Could not read the selected photo."
            } else {
                sourceBytes = loaded.first
                sourceMime = loaded.second
                sourcePreview = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeByteArray(loaded.first, 0, loaded.first.size)?.asImageBitmap()
                }
                status = "Photo loaded (${loaded.first.size / 1024} KB). Enter edit instructions below."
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
            Text("Image studio", style = MaterialTheme.typography.titleLarge)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageStudioMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = {
                            mode = option
                            status = ""
                        },
                        label = { Text(option.label) }
                    )
                }
            }

            if (mode == ImageStudioMode.GENERATE) {
                Text(
                    "Auto uses the saved NVIDIA key for FLUX.2 Klein text-to-image, then falls back to Modal GPU, OpenAI, or Free.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    "Pick any photo and switch between Gemini (existing Settings key), Qwen Image Edit (DashScope or custom NIM), OpenAI, or Modal GPU.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (!cloudAllowed) {
                Text("Enable cloud AI and leave Device-only mode to use Image studio.", style = MaterialTheme.typography.bodySmall)
            }

            if (mode == ImageStudioMode.EDIT) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { photoPicker.launch("image/*") }
                    ) {
                        Text(if (sourceBytes == null) "Pick photo from phone" else "Change photo")
                    }
                    if (sourceBytes != null) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                sourceBytes = null
                                sourcePreview = null
                                status = ""
                            }
                        ) {
                            Text("Remove")
                        }
                    }
                }

                sourcePreview?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Selected photo to edit",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                    )
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = {
                    Text(
                        if (mode == ImageStudioMode.GENERATE) "Describe the picture"
                        else "Describe how to edit this photo"
                    )
                },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (mode == ImageStudioMode.GENERATE) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageAspect.entries.forEach { option ->
                        FilterChip(
                            selected = aspect == option,
                            onClick = { aspect = option },
                            label = { Text(option.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageProvider.entries.forEach { option ->
                        FilterChip(
                            selected = provider == option,
                            onClick = { provider = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageEditProvider.entries.forEach { option ->
                        FilterChip(
                            selected = editProvider == option,
                            onClick = { editProvider = option },
                            label = { Text(option.label) }
                        )
                    }
                }

                val keyHint = when (editProvider) {
                    ImageEditProvider.GEMINI ->
                        if (geminiKey.isBlank()) "Gemini key is empty â€” add it in the Settings tab."
                        else "Using your saved Gemini key from Settings."
                    ImageEditProvider.QWEN ->
                        if (qwenKey.isBlank()) "Qwen Edit key is empty â€” open Setup below to add your DashScope or NIM key."
                        else "Qwen Image Edit key is configured."
                    ImageEditProvider.OPENAI ->
                        if (openAiKey.isBlank()) "OpenAI key is empty â€” open Setup below to add it."
                        else "OpenAI key is configured."
                    ImageEditProvider.MODAL_GPU ->
                        if (modalUrl.isBlank() || modalToken.isBlank()) "Modal URL/token is empty â€” open Setup below to add it."
                        else "Modal GPU is configured."
                }
                Text(keyHint, style = MaterialTheme.typography.bodySmall)
            }

            TextButton(onClick = { showSetup = !showSetup }) {
                Text(if (showSetup) "Hide setup" else "Setup: Qwen Edit, Modal GPU, and OpenAI keys")
            }
            if (showSetup) {
                OutlinedTextField(
                    value = qwenKey,
                    onValueChange = { qwenKey = it },
                    singleLine = true,
                    label = { Text("Qwen Image Edit API key (DashScope / NIM)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qwenUrl,
                    onValueChange = { qwenUrl = it },
                    singleLine = true,
                    label = { Text("Qwen Edit endpoint URL (https)") },
                    supportingText = {
                        Text("Default: Alibaba Cloud DashScope international. Or paste a custom /v1/images/edits NIM URL.")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modalUrl,
                    onValueChange = { modalUrl = it },
                    singleLine = true,
                    label = { Text("Modal image URL (https)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modalToken,
                    onValueChange = { modalToken = it },
                    singleLine = true,
                    label = { Text("Modal image token") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = openAiKey,
                    onValueChange = { openAiKey = it },
                    singleLine = true,
                    label = { Text("OpenAI API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        settings.qwenEditKey = qwenKey
                        settings.qwenEditEndpoint = qwenUrl
                        settings.modalEndpoint = modalUrl
                        settings.modalToken = modalToken
                        settings.openAiKey = openAiKey
                        qwenUrl = settings.qwenEditEndpoint
                        status = "Setup saved on this phone."
                    }) {
                        Text("Save setup")
                    }
                    OutlinedButton(
                        enabled = !busy && qwenKey.isNotBlank(),
                        onClick = {
                            busy = true
                            status = "Testing Qwen Image Edit key..."
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    `in`.diganta.aurabutler.data.ApiKeyChecker.checkQwenImageEdit(qwenKey, qwenUrl)
                                }
                                status = res.message
                                busy = false
                            }
                        }
                    ) {
                        Text("Test Qwen key")
                    }
                }
            }

            val canRun = ImageRouting.isValidPrompt(prompt) &&
                !busy &&
                cloudAllowed &&
                (mode == ImageStudioMode.GENERATE || sourceBytes != null)

            Button(
                enabled = canRun,
                onClick = {
                    busy = true
                    if (mode == ImageStudioMode.GENERATE) {
                        settings.provider = provider
                        status = "Generating..."
                    } else {
                        settings.editProvider = editProvider
                        status = "Editing photo with ${editProvider.label}..."
                    }
                    scope.launch {
                        val outcome = runCatching {
                            withContext(Dispatchers.IO) {
                                if (mode == ImageStudioMode.GENERATE) {
                                    ImageGenerator.generate(
                                        context = context,
                                        settings = settings,
                                        nvidiaKey = `in`.diganta.aurabutler.data.ModelRoutingKeyStore.resolveKey(`in`.diganta.aurabutler.data.ModelRoutingKeyStore(context).fluxApiKey, nvidiaKey),
                                        request = ImageRequest(
                                            prompt = prompt.trim(),
                                            width = aspect.width,
                                            height = aspect.height,
                                            steps = 2,
                                            seed = null
                                        ),
                                        choice = provider
                                    )
                                } else {
                                    val bytes = requireNotNull(sourceBytes) { "Pick a photo first." }
                                    ImageGenerator.edit(
                                        context = context,
                                        settings = settings,
                                        geminiKey = geminiKey,
                                        request = ImageEditRequest(
                                            prompt = prompt.trim(),
                                            sourceBytes = bytes,
                                            sourceMime = sourceMime,
                                            width = aspect.width,
                                            height = aspect.height
                                        ),
                                        choice = editProvider
                                    )
                                }
                            }
                        }
                        outcome.onSuccess { result: GeneratedImage ->
                            preview = withContext(Dispatchers.IO) {
                                BitmapFactory.decodeByteArray(result.bytes, 0, result.bytes.size)?.asImageBitmap()
                            }
                            val verb = if (mode == ImageStudioMode.GENERATE) "Made" else "Edited"
                            status = "$verb with ${result.providerLabel} in " +
                                "${"%.1f".format(result.millis / 1000.0)} s. Saved to ${result.savedTo}."
                        }.onFailure { error ->
                            status = error.message ?: "Image request failed."
                        }
                        busy = false
                    }
                }
            ) {
                Text(
                    when {
                        busy -> "Working..."
                        mode == ImageStudioMode.GENERATE -> "Generate"
                        else -> "Edit photo"
                    }
                )
            }

            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }

            preview?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = "Result picture",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )
            }
        }
    }
}

private fun loadCompressedImage(context: Context, uri: Uri, maxDim: Int = 1536): Pair<ByteArray, String>? {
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
    val finalBitmap = if (longest > maxDim) {
        val scale = maxDim.toFloat() / longest.toFloat()
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(decoded, w, h, true).also {
            if (it !== decoded) decoded.recycle()
        }
    } else {
        decoded
    }

    val out = ByteArrayOutputStream()
    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
    finalBitmap.recycle()
    return out.toByteArray() to "image/jpeg"
}