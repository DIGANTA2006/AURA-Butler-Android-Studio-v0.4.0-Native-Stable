package `in`.diganta.aurabutler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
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
import `in`.diganta.aurabutler.data.ModelRoutingKeyStore
import `in`.diganta.aurabutler.image.NvidiaImageClient
import `in`.diganta.aurabutler.image.NvidiaCosmosVideoClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dedicated encrypted API key & NIM endpoint slots for every model in AURA's routing table.
 * Any blank NVIDIA model key automatically falls back to the main NVIDIA API key in Settings.
 * OpenAI-compatible keys (OpenAI, OpenRouter, Groq, etc.) work with the OpenAI-compatible chat endpoint.
 */
@Composable
internal fun ModelRoutingKeysCard(
    masterNvidiaKey: String,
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
    nemotronKey: String,
    onNemotronKeyChange: (String) -> Unit,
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
    var showAdvancedOverrides by remember { mutableStateOf(false) }  // Default to HIDDEN for cleaner UX
    var testingQwen by remember { mutableStateOf(false) }
    var qwenCheckStatus by remember { mutableStateOf("") }
    var testingFlux by remember { mutableStateOf(false) }
    var fluxCheckStatus by remember { mutableStateOf("") }
    var testingRiva by remember { mutableStateOf(false) }
    var rivaCheckStatus by remember { mutableStateOf("") }
    var testingPageElements by remember { mutableStateOf(false) }
    var pageElementsCheckStatus by remember { mutableStateOf("") }
    var testingCosmos by remember { mutableStateOf(false) }
    var cosmosCheckStatus by remember { mutableStateOf("") }
    var testingNemotron by remember { mutableStateOf(false) }
    var nemotronCheckStatus by remember { mutableStateOf("") }
    var testingSpeechNim by remember { mutableStateOf(false) }
    var speechNimCheckStatus by remember { mutableStateOf("") }
    var testingFourCastNet by remember { mutableStateOf(false) }
    var fourCastNetCheckStatus by remember { mutableStateOf("") }

    val fallbackHint = if (masterNvidiaKey.isNotBlank()) {
        "Optional — leave blank to reuse your main NVIDIA API key."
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
                "Active in-app routes: FLUX.2 Klein image generation, Riva translation, Nemotron Page Elements layout detection, and Cosmos3 reasoning/video. Speech NIM and FourCastNet values are stored for future deployment but are not connected to an Android runtime client in this build. OpenAI-compatible keys (OpenAI, OpenRouter, Groq, etc.) work with the private chat endpoint in Settings. Tap Save settings below to store configured keys encrypted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Qwen Image Edit (synced with Image Studio) - uses DashScope or custom OpenAI-compatible endpoint
            OutlinedTextField(
                value = qwenEditKey,
                onValueChange = onQwenEditKeyChange,
                singleLine = true,
                label = { Text("Qwen Image Edit key (DashScope / OpenAI-compatible)") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = qwenEditUrl,
                onValueChange = onQwenEditUrlChange,
                singleLine = true,
                label = { Text("Qwen Image Edit endpoint URL (https)") },
                supportingText = { Text("DashScope: https://dashscope-intl.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation\nOr any OpenAI-compatible /v1/images/edits endpoint") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !testingQwen && qwenEditKey.isNotBlank(),
                    onClick = {
                        testingQwen = true
                        qwenCheckStatus = "Checking Qwen endpoint..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                ApiKeyChecker.checkQwenImageEdit(qwenEditKey, qwenEditUrl)
                            }
                            qwenCheckStatus = res.message
                            testingQwen = false
                        }
                    }
                ) {
                    Text(if (testingQwen) "Checking..." else "Test Qwen Edit")
                }
            }
            if (qwenCheckStatus.isNotEmpty()) {
                Text(qwenCheckStatus, style = MaterialTheme.typography.bodySmall)
            }

            // Toggle for per-model NVIDIA overrides + downloadable NIMs
            TextButton(onClick = { showAdvancedOverrides = !showAdvancedOverrides }) {
                Text(
                    if (showAdvancedOverrides) "Hide per-model NVIDIA & NIM slots"
                    else "Show per-model slots (FLUX.2, Riva, Page Elements, Cosmos, Nemotron, Speech, FourCastNet)"
                )
            }

            if (showAdvancedOverrides) {
                Text(
                    "Test FLUX sends one real 768px image-generation request to NVIDIA and discards the result. This confirms inference access, not just catalogue access, and may use your NVIDIA model quota.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                NvidiaModelKeyRow(
                    label = "FLUX.2 Klein 4B key (Image creation)",
                    key = fluxKey,
                    masterNvidiaKey = masterNvidiaKey,
                    onKeyChange = onFluxKeyChange,
                    fallbackHint = fallbackHint,
                    testing = testingFlux,
                    onTestingChange = { testingFlux = it },
                    checkStatus = fluxCheckStatus,
                    onCheckStatusChange = { fluxCheckStatus = it },
                    onTestClick = {
                        testingFlux = true
                        fluxCheckStatus = "Checking FLUX.2 key..."
                        scope.launch {
                            val message = withContext(Dispatchers.IO) {
                                runCatching {
                                    NvidiaImageClient.testAccess(
                                        ModelRoutingKeyStore.resolveKey(fluxKey, masterNvidiaKey)
                                    )
                                }
                                    .fold(
                                        onSuccess = { it },
                                        onFailure = { error ->
                                            error.message ?: "FLUX inference check failed."
                                        }
                                    )
                            }
                            fluxCheckStatus = message
                            testingFlux = false
                        }
                    }
                )
                NvidiaModelKeyRow(
                    label = "Riva Translate 4B key (Translation)",
                    key = rivaKey,
                    masterNvidiaKey = masterNvidiaKey,
                    onKeyChange = onRivaKeyChange,
                    fallbackHint = fallbackHint,
                    testing = testingRiva,
                    onTestingChange = { testingRiva = it },
                    checkStatus = rivaCheckStatus,
                    onCheckStatusChange = { rivaCheckStatus = it },
                    onTestClick = {
                        testingRiva = true
                        rivaCheckStatus = "Checking Riva Translate key..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                ApiKeyChecker.check(
                                    ApiKeyChecker.Service.NVIDIA,
                                    ModelRoutingKeyStore.resolveKey(rivaKey, masterNvidiaKey),
                                    ""
                                )
                            }
                            rivaCheckStatus = res.message
                            testingRiva = false
                        }
                    }
                )
                NvidiaModelKeyRow(
                    label = "Nemotron Page Elements v3 key (Documents)",
                    key = pageElementsKey,
                    masterNvidiaKey = masterNvidiaKey,
                    onKeyChange = onPageElementsKeyChange,
                    fallbackHint = fallbackHint,
                    testing = testingPageElements,
                    onTestingChange = { testingPageElements = it },
                    checkStatus = pageElementsCheckStatus,
                    onCheckStatusChange = { pageElementsCheckStatus = it },
                    onTestClick = {
                        testingPageElements = true
                        pageElementsCheckStatus = "Checking Page Elements key..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                ApiKeyChecker.check(
                                    ApiKeyChecker.Service.NVIDIA,
                                    ModelRoutingKeyStore.resolveKey(pageElementsKey, masterNvidiaKey),
                                    ""
                                )
                            }
                            pageElementsCheckStatus = res.message
                            testingPageElements = false
                        }
                    }
                )
                OutlinedTextField(
                    value = pageElementsUrl,
                    onValueChange = onPageElementsUrlChange,
                    singleLine = true,
                    label = { Text("Nemotron Page Elements endpoint URL") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Test Cosmos performs one real 256p, 25-frame video request and discards the MP4. This confirms Cosmos inference access rather than the general NVIDIA catalogue; it may use NVIDIA model quota.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                NvidiaModelKeyRow(
                    label = "Cosmos 3 Nano key (Video)",
                    key = cosmosKey,
                    masterNvidiaKey = masterNvidiaKey,
                    onKeyChange = onCosmosKeyChange,
                    fallbackHint = fallbackHint,
                    testing = testingCosmos,
                    onTestingChange = { testingCosmos = it },
                    checkStatus = cosmosCheckStatus,
                    onCheckStatusChange = { cosmosCheckStatus = it },
                    onTestClick = {
                        testingCosmos = true
                        cosmosCheckStatus = "Checking Cosmos key..."
                        scope.launch {
                            val message = withContext(Dispatchers.IO) {
                                runCatching {
                                    NvidiaCosmosVideoClient.testAccess(
                                        ModelRoutingKeyStore.resolveKey(cosmosKey, masterNvidiaKey)
                                    )
                                }
                                    .fold(
                                        onSuccess = { it },
                                        onFailure = { error ->
                                            error.message ?: "Cosmos video inference check failed."
                                        }
                                    )
                            }
                            cosmosCheckStatus = message
                            testingCosmos = false
                        }
                    }
                )
                NvidiaModelKeyRow(
                    label = "Nemotron 3 Ultra key (Chat)",
                    key = nemotronKey,
                    masterNvidiaKey = masterNvidiaKey,
                    onKeyChange = onNemotronKeyChange,
                    fallbackHint = fallbackHint,
                    testing = testingNemotron,
                    onTestingChange = { testingNemotron = it },
                    checkStatus = nemotronCheckStatus,
                    onCheckStatusChange = { nemotronCheckStatus = it },
                    onTestClick = {
                        testingNemotron = true
                        nemotronCheckStatus = "Checking Nemotron key..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                ApiKeyChecker.check(
                                    ApiKeyChecker.Service.NVIDIA,
                                    ModelRoutingKeyStore.resolveKey(nemotronKey, masterNvidiaKey),
                                    ""
                                )
                            }
                            nemotronCheckStatus = res.message
                            testingNemotron = false
                        }
                    }
                )

                // Speech NIM - add test capability
                OutlinedTextField(
                    value = speechNimKey,
                    onValueChange = onSpeechNimKeyChange,
                    singleLine = true,
                    label = { Text("Whisper / Parakeet NIM key (Speech STT)") },
                    supportingText = { Text("Reserved setting only: this build has no Riva/Whisper gRPC runtime client. A saved key does not activate hosted speech recognition. Local offline speech remains active.") },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !testingSpeechNim && speechNimKey.isNotBlank(),
                        onClick = {
                            testingSpeechNim = true
                            speechNimCheckStatus = "Checking Speech NIM endpoint..."
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    // Test by hitting the models endpoint
                                    ApiKeyChecker.check(ApiKeyChecker.Service.NVIDIA, speechNimKey, speechNimUrl)
                                }
                                speechNimCheckStatus = res.message
                                testingSpeechNim = false
                            }
                        }
                    ) {
                        Text(if (testingSpeechNim) "Checking..." else "Test Speech NIM")
                    }
                }
                if (speechNimCheckStatus.isNotEmpty()) {
                    Text(speechNimCheckStatus, style = MaterialTheme.typography.bodySmall)
                }

                // FourCastNet - add test capability
                OutlinedTextField(
                    value = fourCastNetKey,
                    onValueChange = onFourCastNetKeyChange,
                    singleLine = true,
                    label = { Text("FourCastNet key (Weather NIM)") },
                    supportingText = { Text("Reserved setting only: FourCastNet forecasting is not wired into AURA weather. A running model endpoint and forecast tensor/NetCDF adapter are still required.") },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !testingFourCastNet && fourCastNetKey.isNotBlank(),
                        onClick = {
                            testingFourCastNet = true
                            fourCastNetCheckStatus = "Checking FourCastNet endpoint..."
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    ApiKeyChecker.check(ApiKeyChecker.Service.NVIDIA, fourCastNetKey, fourCastNetUrl)
                                }
                                fourCastNetCheckStatus = res.message
                                testingFourCastNet = false
                            }
                        }
                    ) {
                        Text(if (testingFourCastNet) "Checking..." else "Test FourCastNet")
                    }
                }
                if (fourCastNetCheckStatus.isNotEmpty()) {
                    Text(fourCastNetCheckStatus, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun NvidiaModelKeyRow(
    label: String,
    key: String,
    masterNvidiaKey: String,
    onKeyChange: (String) -> Unit,
    fallbackHint: String,
    testing: Boolean,
    onTestingChange: (Boolean) -> Unit,
    checkStatus: String,
    onCheckStatusChange: (String) -> Unit,
    onTestClick: () -> Unit
) {
    val resolvedKey = ModelRoutingKeyStore.resolveKey(key, masterNvidiaKey)
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = key,
            onValueChange = onKeyChange,
            singleLine = true,
            label = { Text(label) },
            supportingText = { Text(fallbackHint) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !testing && resolvedKey.isNotBlank(),
                onClick = onTestClick
            ) {
                Text(if (testing) "Checking..." else "Test")
            }
        }
        if (checkStatus.isNotEmpty()) {
            Text(checkStatus, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(modifier = Modifier.padding(bottom = 4.dp))
    }
}