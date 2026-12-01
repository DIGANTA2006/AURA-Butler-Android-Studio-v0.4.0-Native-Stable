package `in`.diganta.aurabutler.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import `in`.diganta.aurabutler.files.FileMath
import `in`.diganta.aurabutler.files.FileTools
import `in`.diganta.aurabutler.files.FileToolKind

/** File tools sheet: compress, resize, PDF to JPG/PNG, and images to PDF. Works offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileToolsSheet(visible: Boolean, onDismiss: () -> Unit) {
    if (!visible) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var tool by remember { mutableStateOf(FileToolKind.COMPRESS) }
    var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var amount by remember { mutableStateOf("200") }
    var inMegabytes by remember { mutableStateOf(false) }
    var percent by remember { mutableStateOf("50") }
    var toPng by remember { mutableStateOf(false) }
    var fitA4 by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<List<String>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        if (picked.isNotEmpty()) {
            files = picked
            result = emptyList()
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
            Text("File tools", style = MaterialTheme.typography.titleLarge)
            Text(
                "Runs on your phone. Results are saved to Downloads/Butler.",
                style = MaterialTheme.typography.bodySmall
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FileToolKind.entries.forEach { kind ->
                    FilterChip(
                        selected = tool == kind,
                        onClick = {
                            tool = kind
                            files = emptyList() // A selection is specific to one tool's MIME type.
                            result = emptyList()
                        },
                        label = { Text(kind.label) }
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    picker.launch(
                        when (tool) {
                            FileToolKind.PDF_TO_IMAGES -> arrayOf("application/pdf")
                            FileToolKind.COMPRESS,
                            FileToolKind.RESIZE,
                            FileToolKind.IMAGES_TO_PDF -> arrayOf("image/*")
                        }
                    )
                }
            ) {
                Text(if (files.isEmpty()) "Choose files" else "${files.size} selected: choose again")
            }
            Text(
                when (tool) {
                    FileToolKind.PDF_TO_IMAGES -> "Select PDF files only."
                    FileToolKind.IMAGES_TO_PDF -> "Select multiple image files only; each image becomes one PDF page."
                    FileToolKind.COMPRESS, FileToolKind.RESIZE -> "Select one or more image files."
                },
                style = MaterialTheme.typography.bodySmall
            )

            when (tool) {
                FileToolKind.COMPRESS -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it },
                            singleLine = true,
                            label = { Text("Target size") },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilterChip(
                            selected = !inMegabytes,
                            onClick = { inMegabytes = false },
                            label = { Text("KB") }
                        )
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = inMegabytes,
                            onClick = { inMegabytes = true },
                            label = { Text("MB") }
                        )
                    }
                    Text(
                        "Output is JPG. The image is shrunk until it fits the target. AURA can make an image smaller, but it cannot add detail to make it bigger.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                FileToolKind.RESIZE -> {
                    OutlinedTextField(
                        value = percent,
                        onValueChange = { percent = it },
                        singleLine = true,
                        label = { Text("Size, percent of the original (10 to 100)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                FileToolKind.PDF_TO_IMAGES -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !toPng, onClick = { toPng = false }, label = { Text("JPG") })
                        FilterChip(selected = toPng, onClick = { toPng = true }, label = { Text("PNG") })
                    }
                    Text(
                        "One image per page, up to 60 pages.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                FileToolKind.IMAGES_TO_PDF -> {
                    FilterChip(
                        selected = fitA4,
                        onClick = { fitA4 = !fitA4 },
                        label = { Text("Fit each image to an A4 page") }
                    )
                    Text(
                        "Each selected image becomes one page of a single PDF.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Button(
                enabled = files.isNotEmpty() && !busy,
                onClick = {
                    val request = buildRequest(tool, files, amount, inMegabytes, percent, toPng, fitA4)
                    if (request == null) {
                        result = listOf("Check the number you entered: target 10 KB to 50 MB, or 10 to 100 percent.")
                    } else {
                        busy = true
                        result = emptyList()
                        scope.launch {
                            try {
                                val report = withContext(Dispatchers.IO) {
                                    FileTools.run(context, request)
                                }
                                result = report.outputs.map {
                                    "Saved ${it.name} (${FileMath.sizeLabel(it.sizeBytes)}) to ${it.location}"
                                } + report.problems.map { "Problem: $it" }
                                if (result.isEmpty()) {
                                    result = listOf("No output was created. Check the selected file type and try again.")
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                result = listOf(
                                    "File operation failed: ${error.message ?: error.javaClass.simpleName}"
                                )
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            ) {
                Text(if (busy) "Working..." else tool.actionLabel)
            }

            result.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun buildRequest(
    tool: FileToolKind,
    files: List<Uri>,
    amount: String,
    inMegabytes: Boolean,
    percent: String,
    toPng: Boolean,
    fitA4: Boolean
): FileTools.Request? = when (tool) {
    FileToolKind.COMPRESS -> {
        val bytes = FileMath.parseTargetBytes(amount, inMegabytes)
        if (bytes == null || !FileMath.isValidTarget(bytes)) null else FileTools.Request.Compress(files, bytes)
    }
    FileToolKind.RESIZE -> FileMath.parsePercent(percent)?.let { FileTools.Request.Resize(files, it) }
    FileToolKind.PDF_TO_IMAGES -> FileTools.Request.PdfToImages(files, toPng)
    FileToolKind.IMAGES_TO_PDF -> FileTools.Request.ImagesToPdf(files, fitA4)
}