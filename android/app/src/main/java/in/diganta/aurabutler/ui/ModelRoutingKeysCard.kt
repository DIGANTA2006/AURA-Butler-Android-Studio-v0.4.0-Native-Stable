package `in`.diganta.aurabutler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import `in`.diganta.aurabutler.data.ApiKeyChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dedicated encrypted API key & NIM endpoint slots for every model in AURA's routing table.
 * Blank NVIDIA model override slots automatically inherit the main NVIDIA API key.
 */
@Composable
internal fun ModelRoutingKeysCard(
    hasNvidiaMasterKey: Boolean,
    qwenEditKey: String,
    onQwenEditKeyChange: (String) -> Unit,
    qwenEditUrl: String,
    onQwenEditUrlChange: (String) -> Unit,
    fluxKey: String,
    onFluxKeyChange: (String) -> Unit,
    rivaKey: String,
    onRivaKeyChange: (String) -> Unit,
    pageElementsKey: String,
    onPageElementsKeyChange: (String) -> Unit,
    pageElementsUrl: String,
    onPageElementsUrlChange: (String) -> Unit,
    cosmosKey: String,
    onCosmosKeyChange: (String) -> Unit,
    speechNimKey: String,
    onSpeechNimKeyChange: (String) -> Unit,
    speechNimUrl: String,
    onSpeechNimUrlChange: (String) -> Unit,
    fourCastNetKey: String,
    onFourCastNetKeyChange: (String) -> Unit,
    fourCastNetUrl: String,
    onFourCastNetUrlChange: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var showAdvancedOverrides by remember { mutableStateOf(false) }
    var testingQwen by remember { mutableStateOf(false) }
    var qwenCheckStatus by remember { mutableStateOf("") }

    val fallbackHint = if (hasNvidiaMasterKey) {
        "Optional â€” leave blank to reuse your main NVIDIA API key."
    } else {
        "Paste an nvapi- key here or in the main NVIDIA API key field above."
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Model routing API key slots",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Configure dedicated keys for Qwen Image Edit, FLUX.2 Klein, Riva Translate, Nemotron Page Elements, Cosmos 3, Whisper/Parakeet NIM, and FourCastNet. Tap Save settings below to store all keys encrypted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. Qwen Image Edit (synced with Image Studio)
            OutlinedTextField(
                value = qwenEditKey,
                onValueChange = onQwenEditKeyChange,
                singleLine = true,
                label = { Text("Qwen Image Edit API key (DashScope / NIM)") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = qwenEditUrl,
                onValueChange = onQwenEditUrlChange,
                singleLine = true,
                label = { Text("Qwen Image Edit endpoint URL (https)") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testingQwen && qwenEditKey.isNotBlank(),
                    onClick = {
                        testingQwen = true
                        qwenCheckStatus = "Testing Qwen Image Edit key..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                ApiKeyChecker.checkQwenImageEdit(qwenEditKey, qwenEditUrl)
                            }
                            qwenCheckStatus = res.message
                            testingQwen = false
                        }
                    }
                ) {
                    Text(if (testingQwen) "Testing..." else "Test Qwen key")
                }
            }
            if (qwenCheckStatus.isNotEmpty()) {
                Text(qwenCheckStatus, style = MaterialTheme.typography.bodySmall)
            }

            // Toggle for per-model NVIDIA overrides + downloadable NIMs
            TextButton(onClick = { showAdvancedOverrides = !showAdvancedOverrides }) {
                Text(
                    if (showAdvancedOverrides) "Hide per-model NVIDIA & NIM slots"
                    else "Show per-model slots (FLUX.2, Riva, Page Elements, Cosmos, Speech, FourCastNet)"
                )
            }

            if (showAdvancedOverrides) {
                OutlinedTextField(
                    value = fluxKey,
                    onValueChange = onFluxKeyChange,
                    singleLine = true,
                    label = { Text("FLUX.2 Klein 4B key (Image creation)") },
                    supportingText = { Text(fallbackHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rivaKey,
                    onValueChange = onRivaKeyChange,
                    singleLine = true,
                    label = { Text("Riva Translate 4B key (Translation)") },
                    supportingText = { Text(fallbackHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pageElementsKey,
                    onValueChange = onPageElementsKeyChange,
                    singleLine = true,
                    label = { Text("Nemotron Page Elements v3 key (Documents)") },
                    supportingText = { Text(fallbackHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pageElementsUrl,
                    onValueChange = onPageElementsUrlChange,
                    singleLine = true,
                    label = { Text("Nemotron Page Elements endpoint URL") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cosmosKey,
                    onValueChange = onCosmosKeyChange,
                    singleLine = true,
                    label = { Text("Cosmos 3 Nano / Reasoner key (Video)") },
                    supportingText = { Text(fallbackHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = speechNimKey,
                    onValueChange = onSpeechNimKeyChange,
                    singleLine = true,
                    label = { Text("Whisper / Parakeet NIM key (Speech STT)") },
                    supportingText = { Text("For self-hosted Riva/Whisper NIM. Local offline speech stays active by default.") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = speechNimUrl,
                    onValueChange = onSpeechNimUrlChange,
                    singleLine = true,
                    label = { Text("Whisper / Parakeet NIM URL") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fourCastNetKey,
                    onValueChange = onFourCastNetKeyChange,
                    singleLine = true,
                    label = { Text("FourCastNet key (Weather NIM)") },
                    supportingText = { Text("For NVIDIA Earth-2 / self-hosted FourCastNet GPU NIM.") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fourCastNetUrl,
                    onValueChange = onFourCastNetUrlChange,
                    singleLine = true,
                    label = { Text("FourCastNet NIM endpoint URL") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}