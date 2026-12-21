package `in`.diganta.aurabutler.ui

import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.image.NvidiaCosmosVideoClient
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
    var status by remember { mutableStateOf("") }
    val routingKeys = remember(context) { ModelRoutingKeyStore(context) }
    val effectiveCosmosKey = ModelRoutingKeyStore.resolveKey(routingKeys.cosmosApiKey, nvidiaKey)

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
                "Generate an MP4 from a text prompt with NVIDIA Cosmos3 Nano. AURA saves the result to Movies/AURA. The currently published request schema does not document source-video editing, so this screen exposes the supported text-to-video path.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it.take(2_000) },
                label = { Text("Describe the video") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            )
            Button(
                enabled = prompt.trim().length >= 8 && !busy && effectiveCosmosKey.isNotBlank() && cloudAllowed,
                onClick = {
                    busy = true
                    status = "Generating a short video with NVIDIA Cosmos3 Nano..."
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                NvidiaCosmosVideoClient.generateAndSave(
                                    context = context,
                                    apiKey = effectiveCosmosKey,
                                    prompt = prompt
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
                        Text("Generating...")
                    }
                } else {
                    Text("Generate video")
                }
            }
            if (effectiveCosmosKey.isBlank()) {
                Text("Add a Cosmos-specific or main NVIDIA API key in Settings.", style = MaterialTheme.typography.bodySmall)
            } else if (!cloudAllowed) {
                Text("Cloud AI is disabled or Device-only mode is active. Enable cloud use in Settings first.", style = MaterialTheme.typography.bodySmall)
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                Text("Close")
            }
        }
    }
}
