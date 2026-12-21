package `in`.diganta.aurabutler.ui

import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.image.NvidiaCosmosVideoClient
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A small explicit UI for Cosmos3 Nano video creation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CosmosVideoStudioSheet(
    visible: Boolean,
    nvidiaKey: String,
    cloudAllowed: Boolean,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loadingSource by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var sourceVideo by remember { mutableStateOf<ByteArray?>(null) }
    var sourceVideoName by remember { mutableStateOf("") }
    val routingKeys = remember(context) { ModelRoutingKeyStore(context) }
    val effectiveCosmosKey = ModelRoutingKeyStore.resolveKey(routingKeys.cosmosApiKey, nvidiaKey)
    val cosmosKeySource = when {
        routingKeys.cosmosApiKey.isNotBlank() -> "Using the dedicated Cosmos key saved in Settings."
        nvidiaKey.isNotBlank() -> "Using the main NVIDIA key saved in Settings."
        else -> "No Cosmos or main NVIDIA key is saved. Add one in Settings."
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            loadingSource = true
            status = "Reading selected MP4..."
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { readCosmosSourceVideo(context, uri) }
                }
                result.onSuccess { (bytes, name) ->
                    sourceVideo = bytes
                    sourceVideoName = name
                    status = "Loaded $name (${bytes.size / 1024} KB). Enter instructions to edit the clip."
                }.onFailure { error ->
                    sourceVideo = null
                    sourceVideoName = ""
                    status = error.message ?: "Could not read the selected MP4."
                }
                loadingSource = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Cosmos video studio", style = MaterialTheme.typography.titleLarge)
            Text(
                "Generate an MP4 from a text prompt, or select an MP4 and describe how Cosmos3 Nano should transform it. Source clips are limited to 8 MB and are uploaded to NVIDIA for processing. AURA saves returned videos to Movies/AURA.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                cosmosKeySource,
                style = MaterialTheme.typography.bodySmall,
                color = if (effectiveCosmosKey.isBlank()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { videoPicker.launch("video/mp4") },
                    enabled = !busy && !loadingSource
                ) { Text(if (sourceVideo == null) "Choose source MP4 (optional)" else "Replace source MP4") }
                if (sourceVideo != null) {
                    TextButton(
                        onClick = { sourceVideo = null; sourceVideoName = ""; status = "Source removed. Ready for text-to-video." },
                        enabled = !busy && !loadingSource
                    ) { Text("Clear source") }
                }
            }
            if (loadingSource) CircularProgressIndicator()
            if (sourceVideo != null) {
                Text("Source: $sourceVideoName (${sourceVideo!!.size / 1024} KB)", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it.take(2_000) },
                label = { Text("Describe the video") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            )
            Button(
                enabled = prompt.trim().length >= 8 && !busy && !loadingSource && effectiveCosmosKey.isNotBlank() && cloudAllowed,
                onClick = {
                    busy = true
                    val isEdit = sourceVideo != null
                    status = if (isEdit) "Editing source video with NVIDIA Cosmos3 Nano..." else "Generating a short video with NVIDIA Cosmos3 Nano..."
                    val selectedVideo = sourceVideo
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                NvidiaCosmosVideoClient.generateAndSave(
                                    context = context,
                                    apiKey = effectiveCosmosKey,
                                    prompt = prompt,
                                    inputVideoBytes = selectedVideo
                                )
                            }
                        }
                        status = result.fold(
                            onSuccess = { "Video saved to $it" },
                            onFailure = { it.message ?: "Cosmos video generation failed." }
                        )
                        busy = false
                    }
                }
            ) {
                if (busy) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator()
                        Text(if (sourceVideo == null) "Generating..." else "Editing video...")
                    }
                } else {
                    Text(if (sourceVideo == null) "Generate video" else "Edit video")
                }
            }
            if (effectiveCosmosKey.isNotBlank() && !cloudAllowed) {
                Text("Cloud AI is disabled or Device-only mode is active. Enable cloud use in Settings first.", style = MaterialTheme.typography.bodySmall)
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                Text("Close")
            }
        }
    }
}

private const val COSMOS_MAX_SOURCE_VIDEO_BYTES = 8 * 1024 * 1024

/** Reads only an explicitly selected MP4 and enforces a strict in-memory upload limit. */
private fun readCosmosSourceVideo(context: android.content.Context, uri: Uri): Pair<ByteArray, String> {
    val resolver = context.contentResolver
    var displayName = "selected-video.mp4"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0) displayName = cursor.getString(nameIndex)?.take(160) ?: displayName
        }
    }
    val mime = resolver.getType(uri).orEmpty().lowercase()
    if (mime != "video/mp4" && !displayName.endsWith(".mp4", ignoreCase = true)) {
        throw IOException("Cosmos video editing accepts MP4 files only. Convert the source video to MP4 first.")
    }
    val output = ByteArrayOutputStream()
    resolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > COSMOS_MAX_SOURCE_VIDEO_BYTES) {
                throw IOException("The selected MP4 exceeds 8 MB. Trim or compress the clip before uploading it.")
            }
            output.write(buffer, 0, count)
        }
    } ?: throw IOException("Android could not open the selected MP4.")
    val bytes = output.toByteArray()
    if (bytes.isEmpty()) throw IOException("The selected MP4 is empty.")
    if (!`in`.diganta.aurabutler.image.Mp4ContainerValidator.isValidMp4(bytes)) {
        throw IOException("The selected file does not contain a valid MP4 container. Choose a real .mp4 video and try again.")
    }
    return bytes to displayName
}
