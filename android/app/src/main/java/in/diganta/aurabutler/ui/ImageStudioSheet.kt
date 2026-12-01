package `in`.diganta.aurabutler.ui

import android.graphics.BitmapFactory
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
import `in`.diganta.aurabutler.image.ImageGenerator
import `in`.diganta.aurabutler.image.ImageProvider
import `in`.diganta.aurabutler.image.ImageRequest
import `in`.diganta.aurabutler.image.ImageRouting
import `in`.diganta.aurabutler.image.ImageSettings

/** Image studio: type a prompt, pick a size and provider, and get a picture saved to Pictures/Butler. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageStudioSheet(visible: Boolean, nvidiaKey: String, cloudAllowed: Boolean, onDismiss: () -> Unit) {
    if (!visible) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ImageSettings(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var prompt by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf(ImageAspect.SQUARE_512) }
    var provider by remember { mutableStateOf(settings.provider) }
    var showSetup by remember { mutableStateOf(false) }
    var modalUrl by remember { mutableStateOf(settings.modalEndpoint) }
    var modalToken by remember { mutableStateOf(settings.modalToken) }
    var openAiKey by remember { mutableStateOf(settings.openAiKey) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Image studio", style = MaterialTheme.typography.titleLarge)
            Text(
                "Auto uses the saved NVIDIA key for FLUX.2 Klein text-to-image, then falls back to your other configured image providers.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Editing an arbitrary uploaded photo with Qwen Image Edit is not available from the public NVIDIA key-only endpoint. It needs a separately deployed Qwen NIM. FLUX preview editing currently accepts only NVIDIA sample-image inputs.",
                style = MaterialTheme.typography.bodySmall
            )
            if (!cloudAllowed) {
                Text("Enable cloud AI and leave Device-only mode to generate images.", style = MaterialTheme.typography.bodySmall)
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Describe the picture") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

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

            TextButton(onClick = { showSetup = !showSetup }) {
                Text(if (showSetup) "Hide setup" else "Setup: Modal GPU and OpenAI keys")
            }
            if (showSetup) {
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
                OutlinedButton(onClick = {
                    settings.modalEndpoint = modalUrl
                    settings.modalToken = modalToken
                    settings.openAiKey = openAiKey
                    status = "Setup saved on this phone."
                }) {
                    Text("Save setup")
                }
            }

            Button(
                enabled = ImageRouting.isValidPrompt(prompt) && !busy && cloudAllowed,
                onClick = {
                    settings.provider = provider
                    busy = true
                    status = "Generating..."
                    scope.launch {
                        val outcome = runCatching {
                            withContext(Dispatchers.IO) {
                                ImageGenerator.generate(
                                    context = context,
                                    settings = settings,
                                    nvidiaKey = nvidiaKey,
                                    request = ImageRequest(
                                        prompt = prompt.trim(),
                                        width = aspect.width,
                                        height = aspect.height,
                                        steps = 2,
                                        seed = null
                                    ),
                                    choice = provider
                                )
                            }
                        }
                        outcome.onSuccess { result: GeneratedImage ->
                            preview = withContext(Dispatchers.IO) {
                                BitmapFactory.decodeByteArray(result.bytes, 0, result.bytes.size)?.asImageBitmap()
                            }
                            status = "Made with ${result.providerLabel} in " +
                                "${"%.1f".format(result.millis / 1000.0)} s. Saved to ${result.savedTo}."
                        }.onFailure { error ->
                            status = error.message ?: "Image generation failed."
                        }
                        busy = false
                    }
                }
            ) {
                Text(if (busy) "Working..." else "Generate")
            }

            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }

            preview?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = "Generated picture",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )
            }
        }
    }
}