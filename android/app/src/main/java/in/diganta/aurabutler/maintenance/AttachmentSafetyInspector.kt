package `in`.diganta.aurabutler.maintenance

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Inspects a user-selected file without executing it. This is a heuristic review,
 * not an antivirus engine or a malware-free guarantee. It never deletes files.
 */
object AttachmentSafetyInspector {
    private const val MAX_BYTES = 100L * 1024L * 1024L
    private const val PDF_SCAN_BYTES = 2 * 1024 * 1024
    private val sensitivePermissions = setOf(
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.SEND_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.READ_CONTACTS",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.ACCESS_FINE_LOCATION"
    )
    private val executableExtensions = setOf(
        "apk", "aab", "exe", "msi", "bat", "cmd", "ps1", "vbs", "js", "jar", "dex", "sh", "com"
    )

    data class Report(
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
        val sha256: String,
        val level: String,
        val findings: List<String>
    ) {
        fun formatted(): String = buildString {
            appendLine("File: $name")
            appendLine("MIME type: ${mimeType.ifBlank { "unknown" }}")
            appendLine("Size: $sizeBytes bytes")
            appendLine("SHA-256: $sha256")
            appendLine("Assessment: $level")
            findings.forEach { appendLine("- $it") }
            append("This is a local heuristic inspection, not a malware scan. No file was deleted or executed.")
        }
    }

    @Suppress("DEPRECATION")
    fun inspect(context: Context, uri: Uri): Report {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "selected_file"
        val mime = resolver.getType(uri).orEmpty()
        val extension = name.substringAfterLast('.', "").lowercase()
        val temp = File.createTempFile("aura_file_review_", ".bin", context.cacheDir)
        val findings = mutableListOf<String>()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) {
                            throw IOException("File exceeds the 100 MB local inspection limit.")
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw IOException("Android could not open this selected file.")

            if (total == 0L) findings += "The selected file is empty."
            val prefix = ByteArray(16)
            val prefixCount = FileInputStream(temp).use { it.read(prefix) }.coerceAtLeast(0)
            val header = prefix.copyOf(prefixCount)
            val isPdf = header.size >= 5 && String(header, 0, 5, Charsets.US_ASCII) == "%PDF-"
            val isZip = header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            if (extension in executableExtensions) {
                findings += "Installable or executable file type (.$extension). Do not install/run it unless you trust its source."
            }
            if (extension == "apk" && isZip) {
                val packageInfo = runCatching {
                    context.packageManager.getPackageArchiveInfo(temp.absolutePath, PackageManager.GET_PERMISSIONS)
                }.getOrNull()
                if (packageInfo == null) {
                    findings += "Android could not read the APK package metadata."
                } else {
                    val requested = packageInfo.requestedPermissions.orEmpty().toSet()
                    val sensitive = requested.intersect(sensitivePermissions)
                    if (sensitive.isNotEmpty()) {
                        findings += "APK requests sensitive permissions: ${sensitive.joinToString()}"
                    }
                    findings += "APK package metadata read: ${packageInfo.packageName}. This does not validate its code or signature against malware databases."
                }
            }
            if (extension == "pdf" || isPdf) {
                if (!isPdf) findings += "The extension says PDF, but the file header is not a PDF signature."
                val bytes = ByteArray(PDF_SCAN_BYTES)
                val count = FileInputStream(temp).use { it.read(bytes) }.coerceAtLeast(0)
                val sample = String(bytes, 0, count, Charsets.ISO_8859_1)
                if (Regex("(?i)/JavaScript|/JS\\b|/OpenAction|/Launch|/EmbeddedFiles|/RichMedia").containsMatchIn(sample)) {
                    findings += "PDF contains an active-content marker (JavaScript, launch action, embedded file or rich media). Review it before opening."
                }
            }
            if (isZip) {
                runCatching {
                    ZipFile(temp).use { zip ->
                        val entries = zip.entries()
                        var checked = 0
                        val suspicious = mutableListOf<String>()
                        while (entries.hasMoreElements() && checked < 800) {
                            val entryName = entries.nextElement().name
                            checked++
                            val lower = entryName.lowercase()
                            if (executableExtensions.any { lower.endsWith(".$it") }) {
                                suspicious += entryName.take(150)
                            }
                        }
                        if (suspicious.isNotEmpty()) {
                            findings += "Archive contains executable/installable entries: ${suspicious.take(8).joinToString()}."
                        }
                        if (checked >= 800) findings += "Archive entry inspection stopped at the 800-entry safety limit."
                    }
                }.onFailure { findings += "Archive structure could not be inspected: ${it.javaClass.simpleName}." }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val level = when {
                findings.any { it.contains("active-content") || it.contains("sensitive permissions") || it.contains("executable/installable") } -> "CAUTION — manual review required"
                findings.isNotEmpty() -> "REVIEW — indicators found"
                else -> "NO COMMON INDICATORS — not a malware verdict"
            }
            return Report(name, mime, total, hash, level, findings.ifEmpty { listOf("No common file-type warning patterns were found.") })
        } finally {
            runCatching { temp.delete() }
        }
    }
}